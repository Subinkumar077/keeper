package com.keeper.worker;

import jakarta.annotation.PreDestroy;
import java.net.InetAddress;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "keeper.worker.enabled", havingValue = "true", matchIfMissing = true)
public class DeliveryWorker {

    private static final Logger log = LoggerFactory.getLogger(DeliveryWorker.class);

    private final DeliveryRepository repository;
    private final DeliverySender sender;
    private final WorkerProperties properties;
    private final ExecutorService executor;
    private final AtomicInteger inFlight = new AtomicInteger(0);
    private final String workerId;

    public DeliveryWorker(
            DeliveryRepository repository,
            DeliverySender sender,
            WorkerProperties properties
    ) {
        this.repository = repository;
        this.sender = sender;
        this.properties = properties;
        int concurrency = Math.max(1, properties.getWorker().getConcurrency());
        this.executor = Executors.newFixedThreadPool(concurrency, runnable -> {
            Thread thread = new Thread(runnable);
            thread.setName("keeper-delivery-" + thread.threadId());
            thread.setDaemon(true);
            return thread;
        });
        this.workerId = buildWorkerId();
        log.info("Delivery worker started: id={} concurrency={} batch={} pollMs={}",
                workerId, concurrency, properties.getWorker().getBatch(), properties.getWorker().getPollMs());
    }

    @Scheduled(fixedDelayString = "${keeper.worker.poll-ms:1000}")
    public void poll() {
        int concurrency = Math.max(1, properties.getWorker().getConcurrency());
        int freeSlots = concurrency - inFlight.get();
        if (freeSlots <= 0) {
            return;
        }
        int limit = Math.min(freeSlots, Math.max(1, properties.getWorker().getBatch()));
        List<ClaimedDelivery> claimed;
        try {
            claimed = repository.claimBatch(workerId, limit, properties.getLeaseSeconds());
        } catch (Exception e) {
            log.warn("Failed to claim deliveries: {}", e.getMessage());
            return;
        }

        for (ClaimedDelivery delivery : claimed) {
            inFlight.incrementAndGet();
            executor.submit(() -> executeAndRecord(delivery));
        }
    }

    private void executeAndRecord(ClaimedDelivery delivery) {
        try {
            DeliveryExecutionResult result = sender.send(delivery);
            boolean recorded = repository.recordOutcome(
                    delivery,
                    result,
                    properties.getRetry().getBaseSeconds(),
                    properties.getRetry().getMaxSeconds(),
                    properties.getRetry().getJitter()
            );
            if (!recorded) {
                log.warn("Lease expired before write-back for delivery={} attempt={}; discarding stale result",
                        delivery.id(), delivery.attemptCount());
            }
        } catch (Exception e) {
            log.error("Unexpected error delivering id={}: {}", delivery.id(), e.getMessage(), e);
        } finally {
            inFlight.decrementAndGet();
        }
    }

    @PreDestroy
    public void shutdown() {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    private static String buildWorkerId() {
        String host = "unknown";
        try {
            host = InetAddress.getLocalHost().getHostName();
        } catch (Exception ignored) {
        }
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        return host + "-" + suffix;
    }
}
