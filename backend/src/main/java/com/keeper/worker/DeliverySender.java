package com.keeper.worker;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Iterator;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public class DeliverySender {

    private final WorkerProperties properties;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public DeliverySender(WorkerProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(properties.getConnectTimeoutMs()))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    public DeliveryExecutionResult send(ClaimedDelivery delivery) {
        if ("simulated".equalsIgnoreCase(delivery.kind())) {
            return sendSimulated(delivery);
        }
        return sendHttp(delivery);
    }

    private DeliveryExecutionResult sendSimulated(ClaimedDelivery delivery) {
        Instant startedAt = Instant.now();
        String mode = delivery.simMode() != null ? delivery.simMode().toLowerCase() : "healthy";
        try {
            return switch (mode) {
                case "fail" -> {
                    Thread.sleep(50);
                    int status = delivery.simStatusCode() > 0 ? delivery.simStatusCode() : 500;
                    String body = "{\"simulated\":\"fail\"}";
                    Instant finishedAt = Instant.now();
                    yield new DeliveryExecutionResult(
                            startedAt,
                            finishedAt,
                            durationMs(startedAt, finishedAt),
                            status,
                            body,
                            DeliveryResultClassifier.classifyHttpStatus(status, body, null)
                    );
                }
                case "slow" -> {
                    int delayMs = Math.max(0, delivery.simDelayMs());
                    if (delayMs >= delivery.timeoutMs()) {
                        Thread.sleep(delivery.timeoutMs());
                        Instant finishedAt = Instant.now();
                        yield new DeliveryExecutionResult(
                                startedAt,
                                finishedAt,
                                durationMs(startedAt, finishedAt),
                                null,
                                null,
                                DeliveryResultClassifier.classifyTimeout(
                                        "Simulated timeout after " + delivery.timeoutMs() + "ms"
                                )
                        );
                    }
                    Thread.sleep(delayMs);
                    String body = "{\"simulated\":\"ok\"}";
                    Instant finishedAt = Instant.now();
                    yield new DeliveryExecutionResult(
                            startedAt,
                            finishedAt,
                            durationMs(startedAt, finishedAt),
                            200,
                            body,
                            DeliveryResultClassifier.classifyHttpStatus(200, body, null)
                    );
                }
                default -> {
                    Thread.sleep(50);
                    String body = "{\"simulated\":\"ok\"}";
                    Instant finishedAt = Instant.now();
                    yield new DeliveryExecutionResult(
                            startedAt,
                            finishedAt,
                            durationMs(startedAt, finishedAt),
                            200,
                            body,
                            DeliveryResultClassifier.classifyHttpStatus(200, body, null)
                    );
                }
            };
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            Instant finishedAt = Instant.now();
            return new DeliveryExecutionResult(
                    startedAt,
                    finishedAt,
                    durationMs(startedAt, finishedAt),
                    null,
                    null,
                    DeliveryResultClassifier.classifyIoError("InterruptedException: " + e.getMessage())
            );
        }
    }

    private DeliveryExecutionResult sendHttp(ClaimedDelivery delivery) {
        Instant startedAt = Instant.now();
        if (!properties.isAllowRealTargets()) {
            Instant finishedAt = Instant.now();
            return new DeliveryExecutionResult(
                    startedAt,
                    finishedAt,
                    durationMs(startedAt, finishedAt),
                    null,
                    null,
                    DeliveryResultClassifier.classifyPermanentError(
                            "Real targets are disabled on this instance"
                    )
            );
        }

        byte[] payloadBytes = delivery.payloadRaw().getBytes(StandardCharsets.UTF_8);
        String contentType = extractContentType(delivery.headersJson());

        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(delivery.targetUrl()))
                .timeout(Duration.ofMillis(delivery.timeoutMs()))
                .header("Content-Type", contentType)
                .header("X-Keeper-Event-Id", delivery.eventId().toString())
                .header("X-Keeper-Delivery-Id", delivery.id().toString())
                .header("X-Keeper-Attempt", String.valueOf(delivery.attemptCount()))
                .header("X-Keeper-Source", delivery.sourceSlug())
                .header("X-Keeper-Event-Type", delivery.eventType())
                .POST(HttpRequest.BodyPublishers.ofByteArray(payloadBytes));

        String signature = HmacSigner.sign(payloadBytes, delivery.signingSecret());
        if (signature != null) {
            builder.header("X-Keeper-Signature", signature);
        }

        try {
            HttpResponse<String> response = httpClient.send(
                    builder.build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)
            );
            Instant finishedAt = Instant.now();
            String snippet = DeliveryResultClassifier.truncateSnippet(response.body());
            String retryAfter = response.headers().firstValue("Retry-After").orElse(null);
            return new DeliveryExecutionResult(
                    startedAt,
                    finishedAt,
                    durationMs(startedAt, finishedAt),
                    response.statusCode(),
                    snippet,
                    DeliveryResultClassifier.classifyHttpStatus(response.statusCode(), snippet, retryAfter)
            );
        } catch (HttpTimeoutException e) {
            Instant finishedAt = Instant.now();
            return new DeliveryExecutionResult(
                    startedAt,
                    finishedAt,
                    durationMs(startedAt, finishedAt),
                    null,
                    null,
                    DeliveryResultClassifier.classifyTimeout(formatException(e))
            );
        } catch (IOException e) {
            Instant finishedAt = Instant.now();
            return new DeliveryExecutionResult(
                    startedAt,
                    finishedAt,
                    durationMs(startedAt, finishedAt),
                    null,
                    null,
                    DeliveryResultClassifier.classifyIoError(formatException(e))
            );
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            Instant finishedAt = Instant.now();
            return new DeliveryExecutionResult(
                    startedAt,
                    finishedAt,
                    durationMs(startedAt, finishedAt),
                    null,
                    null,
                    DeliveryResultClassifier.classifyIoError(formatException(e))
            );
        } catch (IllegalArgumentException e) {
            Instant finishedAt = Instant.now();
            return new DeliveryExecutionResult(
                    startedAt,
                    finishedAt,
                    durationMs(startedAt, finishedAt),
                    null,
                    null,
                    DeliveryResultClassifier.classifyPermanentError(formatException(e))
            );
        }
    }

    private String extractContentType(String headersJson) {
        if (headersJson == null || headersJson.isBlank()) {
            return "application/json";
        }
        try {
            JsonNode node = objectMapper.readTree(headersJson);
            if (node != null && node.isObject()) {
                Iterator<Map.Entry<String, JsonNode>> fields = node.fields();
                while (fields.hasNext()) {
                    Map.Entry<String, JsonNode> entry = fields.next();
                    if ("content-type".equalsIgnoreCase(entry.getKey())) {
                        JsonNode val = entry.getValue();
                        if (val.isTextual() && !val.asText().isBlank()) {
                            return val.asText().trim();
                        }
                        if (val.isArray() && !val.isEmpty() && val.get(0).isTextual()) {
                            String first = val.get(0).asText().trim();
                            if (!first.isEmpty()) {
                                return first;
                            }
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return "application/json";
    }

    private static int durationMs(Instant startedAt, Instant finishedAt) {
        return (int) Math.max(0L, finishedAt.toEpochMilli() - startedAt.toEpochMilli());
    }

    private static String formatException(Exception e) {
        String msg = e.getMessage();
        String base = e.getClass().getSimpleName();
        if (msg == null || msg.isBlank()) {
            return base;
        }
        String combined = base + ": " + msg.replace('\r', ' ').replace('\n', ' ').trim();
        return combined.length() > 240 ? combined.substring(0, 240) : combined;
    }
}
