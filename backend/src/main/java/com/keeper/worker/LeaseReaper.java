package com.keeper.worker;

import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "keeper.worker.enabled", havingValue = "true", matchIfMissing = true)
public class LeaseReaper {

    private static final Logger log = LoggerFactory.getLogger(LeaseReaper.class);

    private final DeliveryRepository repository;
    private final WorkerProperties properties;

    public LeaseReaper(DeliveryRepository repository, WorkerProperties properties) {
        this.repository = repository;
        this.properties = properties;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void reapOnStartup() {
        reap();
    }

    @Scheduled(fixedDelayString = "${keeper.lease-reaper.interval-ms:15000}")
    public void reap() {
        List<DeliveryRepository.ExpiredLeaseRow> expired;
        try {
            expired = repository.findExpiredLeases();
        } catch (Exception e) {
            log.warn("Failed to scan expired leases: {}", e.getMessage());
            return;
        }
        int recovered = 0;
        for (DeliveryRepository.ExpiredLeaseRow row : expired) {
            try {
                if (repository.reapLease(
                        row,
                        properties.getRetry().getBaseSeconds(),
                        properties.getRetry().getMaxSeconds(),
                        properties.getRetry().getJitter()
                )) {
                    recovered++;
                }
            } catch (Exception e) {
                log.warn("Failed to reap expired lease for delivery={}: {}", row.id(), e.getMessage());
            }
        }
        if (recovered > 0) {
            log.info("Lease reaper recovered {} expired deliveries", recovered);
        }
    }
}
