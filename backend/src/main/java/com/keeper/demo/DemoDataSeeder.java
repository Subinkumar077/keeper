package com.keeper.demo;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.keeper.ingest.SummaryRefExtractor;
import com.keeper.worker.AttemptOutcome;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@ConditionalOnProperty(name = "keeper.seed-demo", havingValue = "true")
public class DemoDataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);

    private static final String[] CUSTOMERS = {
            "ananya.rao@example.com",
            "marcus.bell@example.com",
            "hannah.cho@example.com",
            "devon.brooks@example.com",
            "tara.singh@example.com",
            "omar.hassan@example.com",
            "claire.martin@example.com",
            "kenji.sato@example.com",
            "elena.popov@example.com",
            "samir.kulkarni@example.com"
    };

    private static final String[] CURRENCIES = {"usd", "eur", "gbp"};
    private static final int[] BACKOFF_GAPS_SECONDS = {5, 10, 20, 40};

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    public DemoDataSeeder(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        Integer existingSources = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM sources", Integer.class);
        if (existingSources != null && existingSources > 0) {
            log.info("Demo seed skipped: sources table already has {} rows", existingSources);
            return;
        }

        Random rng = new Random(42L);
        Instant now = Instant.now();
        ZonedDateTime utcToday = now.atZone(ZoneOffset.UTC).toLocalDate().atStartOfDay(ZoneOffset.UTC);
        Instant outageStart = utcToday.minusDays(1).plusHours(14).toInstant();
        Instant outageEnd = outageStart.plus(Duration.ofMinutes(30));

        UUID stripeId = fixedUuid(rng);
        UUID shopifyId = fixedUuid(rng);
        UUID githubId = fixedUuid(rng);

        insertSource(stripeId, "stripe", "Stripe", "demo_stripe_token", now.minus(Duration.ofDays(5)));
        insertSource(shopifyId, "shopify", "Shopify", "demo_shopify_token", now.minus(Duration.ofDays(5)));
        insertSource(githubId, "github", "GitHub", "demo_github_token", now.minus(Duration.ofDays(5)));

        UUID storeAppId = fixedUuid(rng);
        UUID analyticsId = fixedUuid(rng);
        UUID legacyErpId = fixedUuid(rng);
        UUID fulfilmentId = fixedUuid(rng);

        insertDestination(storeAppId, "store-app", "Store App", "internal://sim/store-app", "simulated",
                "whsec_demo_store_app", 5, 2000, 5000, 2, "healthy", 200, 0, now.minus(Duration.ofDays(5)));
        insertDestination(analyticsId, "analytics-app", "Analytics", "internal://sim/analytics-app", "simulated",
                null, 5, 2000, 5000, 2, "healthy", 200, 0, now.minus(Duration.ofDays(5)));
        insertDestination(legacyErpId, "legacy-erp", "Legacy ERP", "internal://sim/legacy-erp", "simulated",
                null, 5, 2000, 5000, 2, "fail", 500, 0, now.minus(Duration.ofDays(5)));
        insertDestination(fulfilmentId, "fulfilment", "Fulfilment API", "internal://sim/fulfilment", "simulated",
                null, 5, 2000, 5000, 2, "slow", 500, 8000, now.minus(Duration.ofDays(5)));

        insertSubscription(fixedUuid(rng), stripeId, storeAppId, now.minus(Duration.ofDays(5)));
        insertSubscription(fixedUuid(rng), stripeId, analyticsId, now.minus(Duration.ofDays(5)));
        insertSubscription(fixedUuid(rng), stripeId, legacyErpId, now.minus(Duration.ofDays(5)));
        insertSubscription(fixedUuid(rng), shopifyId, storeAppId, now.minus(Duration.ofDays(5)));
        insertSubscription(fixedUuid(rng), shopifyId, fulfilmentId, now.minus(Duration.ofDays(5)));
        insertSubscription(fixedUuid(rng), githubId, analyticsId, now.minus(Duration.ofDays(5)));

        int eventCount = 0;
        int deliveryCount = 0;
        int attemptCount = 0;
        int recoveredCreated = 0;
        int retryingCreated = 0;

        // 12 Stripe events inside yesterday's 30-minute Legacy ERP outage window
        for (int i = 0; i < 12; i++) {
            Instant receivedAt = outageStart.plusSeconds(i * 140L + rng.nextInt(40));
            boolean refund = (i == 4 || i == 9);
            String eventType = refund ? "charge.refunded" : "payment_intent.succeeded";
            String extId = "evt_outage_" + (1000 + i);
            String payload = buildStripePayload(extId, eventType, rng);
            String headers = "{\"content-type\":\"application/json\",\"stripe-signature\":\"t=seed\"}";
            UUID eventId = insertEvent(rng, stripeId, "stripe", extId, eventType, headers, payload, true, receivedAt);
            eventCount++;

            // Healthy apps succeed immediately
            attemptCount += insertSucceededDelivery(rng, eventId, storeAppId, receivedAt, 0);
            attemptCount += insertSucceededDelivery(rng, eventId, analyticsId, receivedAt, 0);
            deliveryCount += 2;

            // Legacy ERP fails after 5 attempts with 5s, 10s, 20s, 40s gaps
            UUID failedDeliveryId = insertFailedWithBackoff(rng, eventId, legacyErpId, receivedAt, 500);
            deliveryCount++;
            attemptCount += 5;

            // Mark 2 of them as recovered by a later succeeded replay
            if (recoveredCreated < 2 && i < 2) {
                Instant replayAt = outageEnd.plus(Duration.ofMinutes(45 + i * 5L));
                attemptCount += insertSucceededDelivery(rng, eventId, legacyErpId, replayAt, 0, failedDeliveryId);
                deliveryCount++;
                recoveredCreated++;
            }
        }

        // 24 Stripe events spread over the last 3 days outside the outage window
        for (int i = 0; i < 24; i++) {
            Instant receivedAt = randomTimeOutsideWindow(rng, now, outageStart, outageEnd, 72);
            boolean refund = (i % 6 == 0);
            String eventType = refund ? "charge.refunded" : "payment_intent.succeeded";
            String extId = "evt_seed_s_" + (2000 + i);
            String payload = buildStripePayload(extId, eventType, rng);
            String headers = "{\"content-type\":\"application/json\"}";
            UUID eventId = insertEvent(rng, stripeId, "stripe", extId, eventType, headers, payload, true, receivedAt);
            eventCount++;

            attemptCount += insertSucceededDelivery(rng, eventId, storeAppId, receivedAt, 0);
            attemptCount += insertSucceededDelivery(rng, eventId, analyticsId, receivedAt, 0);
            deliveryCount += 2;

            if (retryingCreated < 3 && i >= 21) {
                insertRetryingDelivery(rng, eventId, legacyErpId, now.minus(Duration.ofMinutes(15 - retryingCreated * 2L)),
                        now.plus(Duration.ofHours(6)));
                deliveryCount++;
                attemptCount += 3;
                retryingCreated++;
            } else {
                attemptCount += insertSucceededDelivery(rng, eventId, legacyErpId, receivedAt, 0);
                deliveryCount++;
            }
        }

        // 13 Shopify orders/create events
        for (int i = 0; i < 13; i++) {
            Instant receivedAt = randomTimeOutsideWindow(rng, now, outageStart, outageEnd, 70);
            long orderId = 5400000100L + i;
            int orderNumber = 1001 + i;
            String customer = CUSTOMERS[rng.nextInt(CUSTOMERS.length)];
            String currency = CURRENCIES[rng.nextInt(CURRENCIES.length)].toUpperCase(Locale.ROOT);
            String price = String.format(Locale.ROOT, "%.2f", (25 + rng.nextInt(260)) + 0.50);
            String payload = """
                    {"id":%d,"order_number":%d,"email":"%s","currency":"%s","total_price":"%s","financial_status":"paid"}
                    """.formatted(orderId, orderNumber, customer, currency, price).trim();
            String headers = "{\"content-type\":\"application/json\",\"x-shopify-topic\":\"orders/create\"}";
            UUID eventId = insertEvent(rng, shopifyId, "shopify", "shp_" + orderId, "orders/create",
                    headers, payload, true, receivedAt);
            eventCount++;

            attemptCount += insertSucceededDelivery(rng, eventId, storeAppId, receivedAt, 0);
            attemptCount += insertSucceededDelivery(rng, eventId, fulfilmentId, receivedAt, 0);
            deliveryCount += 2;
        }

        // 8 GitHub push events
        String[] repos = {"acme-store/storefront", "acme-store/checkout-api", "acme-store/inventory-sync"};
        for (int i = 0; i < 8; i++) {
            Instant receivedAt = randomTimeOutsideWindow(rng, now, outageStart, outageEnd, 68);
            String repo = repos[i % repos.length];
            String sha = randomHex(rng, 40);
            String extId = "gh_" + (3000 + i);
            String payload = """
                    {"ref":"refs/heads/main","after":"%s","repository":{"full_name":"%s"},"pusher":{"name":"riya"}}
                    """.formatted(sha, repo).trim();
            String headers = "{\"content-type\":\"application/json\",\"x-github-event\":\"push\"}";
            UUID eventId = insertEvent(rng, githubId, "github", extId, "push",
                    headers, payload, true, receivedAt);
            eventCount++;

            attemptCount += insertSucceededDelivery(rng, eventId, analyticsId, receivedAt, 0);
            deliveryCount++;
        }

        // 2 events with unknown shape (null summary_ref)
        for (int i = 0; i < 2; i++) {
            Instant receivedAt = now.minus(Duration.ofHours(6 + i * 11L));
            String extId = "evt_unknown_" + (4000 + i);
            String payload = """
                    {"id":"%s","type":"merchant.notice","detail":"routine check %d"}
                    """.formatted(extId, i + 1).trim();
            String headers = "{\"content-type\":\"application/json\"}";
            UUID eventId = insertEvent(rng, stripeId, "stripe", extId, "merchant.notice",
                    headers, payload, true, receivedAt);
            eventCount++;

            attemptCount += insertSucceededDelivery(rng, eventId, storeAppId, receivedAt, 0);
            attemptCount += insertSucceededDelivery(rng, eventId, analyticsId, receivedAt, 0);
            attemptCount += insertSucceededDelivery(rng, eventId, legacyErpId, receivedAt, 0);
            deliveryCount += 3;
        }

        // 1 invalid JSON event (payload_json NULL, event_type "unknown")
        Instant badJsonTime = now.minus(Duration.ofHours(10));
        UUID badEventId = insertEvent(rng, githubId, "github", "evt_bad_json_1", "unknown",
                "{\"content-type\":\"text/plain\"}",
                "legacy hook payload: deploy=ok host=web-2",
                false, badJsonTime);
        eventCount++;
        attemptCount += insertSucceededDelivery(rng, badEventId, analyticsId, badJsonTime, 0);
        deliveryCount++;

        log.info("Demo seed inserted: sources=3 destinations=4 subscriptions=6 events={} deliveries={} attempts={}",
                eventCount, deliveryCount, attemptCount);
    }

    private void insertSource(UUID id, String slug, String name, String token, Instant createdAt) {
        jdbcTemplate.update(
                "INSERT INTO sources (id, slug, name, ingest_token, is_active, created_at) VALUES (?, ?, ?, ?, TRUE, ?)",
                id, slug, name, token, Timestamp.from(createdAt)
        );
    }

    private void insertDestination(
            UUID id, String slug, String name, String targetUrl, String kind,
            String signingSecret, int maxAttempts, int connectTimeoutMs, int timeoutMs,
            int maxInFlight, String simMode, int simStatusCode, int simDelayMs, Instant createdAt
    ) {
        jdbcTemplate.update(
                """
                INSERT INTO destinations (
                    id, slug, name, target_url, kind, signing_secret, max_attempts,
                    connect_timeout_ms, timeout_ms, max_in_flight, is_paused,
                    sim_mode, sim_status_code, sim_delay_ms, created_at, updated_at
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, FALSE, ?, ?, ?, ?, ?)
                """,
                id, slug, name, targetUrl, kind, signingSecret, maxAttempts,
                connectTimeoutMs, timeoutMs, maxInFlight, simMode, simStatusCode, simDelayMs,
                Timestamp.from(createdAt), Timestamp.from(createdAt)
        );
    }

    private void insertSubscription(UUID id, UUID sourceId, UUID destinationId, Instant createdAt) {
        jdbcTemplate.update(
                "INSERT INTO subscriptions (id, source_id, destination_id, is_active, created_at) VALUES (?, ?, ?, TRUE, ?)",
                id, sourceId, destinationId, Timestamp.from(createdAt)
        );
    }

    private UUID insertEvent(
            Random rng, UUID sourceId, String sourceSlug, String externalEventId,
            String eventType, String headersJson, String payloadRaw, boolean validJson, Instant receivedAt
    ) {
        String summaryRef = null;
        String payloadJsonString = null;
        if (validJson) {
            payloadJsonString = payloadRaw;
            try {
                JsonNode node = objectMapper.readTree(payloadRaw);
                summaryRef = SummaryRefExtractor.extract(sourceSlug, node);
            } catch (Exception ignored) {
            }
        }
        UUID eventId = fixedUuid(rng);
        jdbcTemplate.update(
                """
                INSERT INTO events (
                    id, source_id, external_event_id, event_type, summary_ref,
                    headers_json, payload_raw, payload_json, received_at
                )
                VALUES (?, ?, ?, ?, ?, CAST(? AS jsonb), ?, CAST(? AS jsonb), ?)
                """,
                eventId, sourceId, externalEventId, eventType, summaryRef,
                headersJson, payloadRaw, payloadJsonString, Timestamp.from(receivedAt)
        );
        return eventId;
    }

    private int insertSucceededDelivery(Random rng, UUID eventId, UUID destinationId, Instant createdAt, int extraLagMs) {
        return insertSucceededDelivery(rng, eventId, destinationId, createdAt, extraLagMs, null);
    }

    private int insertSucceededDelivery(
            Random rng, UUID eventId, UUID destinationId, Instant createdAt, int extraLagMs, UUID replayedFromId
    ) {
        UUID deliveryId = fixedUuid(rng);
        int durationMs = 40 + rng.nextInt(861);
        Instant startedAt = createdAt.plusMillis(120 + extraLagMs);
        Instant finishedAt = startedAt.plusMillis(durationMs);

        jdbcTemplate.update(
                """
                INSERT INTO deliveries (
                    id, event_id, destination_id, replayed_from_delivery_id, status,
                    attempt_count, max_attempts, next_attempt_at,
                    last_http_status, last_error, last_duration_ms, last_attempted_at,
                    completed_at, created_at, updated_at
                )
                VALUES (?, ?, ?, ?, 'succeeded', 1, 5, ?, 200, NULL, ?, ?, ?, ?, ?)
                """,
                deliveryId, eventId, destinationId, replayedFromId,
                Timestamp.from(finishedAt), durationMs, Timestamp.from(finishedAt),
                Timestamp.from(finishedAt), Timestamp.from(createdAt), Timestamp.from(finishedAt)
        );

        jdbcTemplate.update(
                """
                INSERT INTO delivery_attempts (
                    id, delivery_id, attempt_number, started_at, finished_at,
                    duration_ms, http_status, response_snippet, error_message, outcome
                )
                VALUES (?, ?, 1, ?, ?, ?, 200, '{"received":true}', NULL, ?)
                """,
                fixedUuid(rng), deliveryId, Timestamp.from(startedAt), Timestamp.from(finishedAt),
                durationMs, AttemptOutcome.SUCCEEDED
        );
        return 1;
    }

    private UUID insertFailedWithBackoff(Random rng, UUID eventId, UUID destinationId, Instant createdAt, int statusCode) {
        UUID deliveryId = fixedUuid(rng);
        Instant cursor = createdAt.plusMillis(150);
        Instant lastFinished = cursor;
        int lastDuration = 50;
        String error = "HTTP " + statusCode + ": {\"error\":\"downstream unavailable\"}";

        jdbcTemplate.update(
                """
                INSERT INTO deliveries (
                    id, event_id, destination_id, status,
                    attempt_count, max_attempts, next_attempt_at,
                    last_http_status, last_error, last_duration_ms, last_attempted_at,
                    completed_at, created_at, updated_at
                )
                VALUES (?, ?, ?, 'failed', 5, 5, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                deliveryId, eventId, destinationId,
                Timestamp.from(createdAt), statusCode, error, lastDuration,
                Timestamp.from(createdAt), Timestamp.from(createdAt),
                Timestamp.from(createdAt), Timestamp.from(createdAt)
        );

        for (int attempt = 1; attempt <= 5; attempt++) {
            int durationMs = 45 + rng.nextInt(120);
            Instant startedAt = cursor;
            Instant finishedAt = startedAt.plusMillis(durationMs);
            jdbcTemplate.update(
                    """
                    INSERT INTO delivery_attempts (
                        id, delivery_id, attempt_number, started_at, finished_at,
                        duration_ms, http_status, response_snippet, error_message, outcome
                    )
                    VALUES (?, ?, ?, ?, ?, ?, ?, '{"error":"downstream unavailable"}', ?, ?)
                    """,
                    fixedUuid(rng), deliveryId, attempt,
                    Timestamp.from(startedAt), Timestamp.from(finishedAt),
                    durationMs, statusCode, error, AttemptOutcome.FAILED
            );
            lastFinished = finishedAt;
            lastDuration = durationMs;
            if (attempt <= BACKOFF_GAPS_SECONDS.length) {
                cursor = finishedAt.plusSeconds(BACKOFF_GAPS_SECONDS[attempt - 1]);
            }
        }

        jdbcTemplate.update(
                """
                UPDATE deliveries
                SET next_attempt_at = ?, last_duration_ms = ?, last_attempted_at = ?,
                    completed_at = ?, updated_at = ?
                WHERE id = ?
                """,
                Timestamp.from(lastFinished), lastDuration, Timestamp.from(lastFinished),
                Timestamp.from(lastFinished), Timestamp.from(lastFinished), deliveryId
        );
        return deliveryId;
    }

    private void insertRetryingDelivery(
            Random rng, UUID eventId, UUID destinationId, Instant createdAt, Instant nextAttemptAt
    ) {
        UUID deliveryId = fixedUuid(rng);
        String error = "HTTP 500: {\"error\":\"downstream unavailable\"}";

        jdbcTemplate.update(
                """
                INSERT INTO deliveries (
                    id, event_id, destination_id, status,
                    attempt_count, max_attempts, next_attempt_at,
                    last_http_status, last_error, last_duration_ms, last_attempted_at,
                    completed_at, created_at, updated_at
                )
                VALUES (?, ?, ?, 'retrying', 3, 5, ?, 500, ?, 90, ?, NULL, ?, ?)
                """,
                deliveryId, eventId, destinationId,
                Timestamp.from(nextAttemptAt), error, Timestamp.from(createdAt),
                Timestamp.from(createdAt), Timestamp.from(createdAt)
        );

        Instant cursor = createdAt.plusMillis(120);
        Instant lastFinished = cursor;
        int lastDuration = 90;
        for (int attempt = 1; attempt <= 3; attempt++) {
            int durationMs = 55 + rng.nextInt(90);
            Instant startedAt = cursor;
            Instant finishedAt = startedAt.plusMillis(durationMs);
            jdbcTemplate.update(
                    """
                    INSERT INTO delivery_attempts (
                        id, delivery_id, attempt_number, started_at, finished_at,
                        duration_ms, http_status, response_snippet, error_message, outcome
                    )
                    VALUES (?, ?, ?, ?, ?, ?, 500, '{"error":"downstream unavailable"}', ?, ?)
                    """,
                    fixedUuid(rng), deliveryId, attempt,
                    Timestamp.from(startedAt), Timestamp.from(finishedAt),
                    durationMs, error, AttemptOutcome.FAILED
            );
            lastFinished = finishedAt;
            lastDuration = durationMs;
            if (attempt <= 2) {
                cursor = finishedAt.plusSeconds(BACKOFF_GAPS_SECONDS[attempt - 1]);
            }
        }

        jdbcTemplate.update(
                "UPDATE deliveries SET last_duration_ms = ?, last_attempted_at = ?, updated_at = ? WHERE id = ?",
                lastDuration, Timestamp.from(lastFinished), Timestamp.from(lastFinished), deliveryId
        );
    }

    private String buildStripePayload(String eventId, String eventType, Random rng) {
        String piId = "pi_3Q" + randomHex(rng, 12);
        String customer = CUSTOMERS[rng.nextInt(CUSTOMERS.length)];
        String currency = CURRENCIES[rng.nextInt(CURRENCIES.length)];
        int amount = rng.nextInt(15, 250) * 100 + 99;
        return """
                {"id":"%s","type":"%s","data":{"object":{"id":"%s","amount":%d,"currency":"%s","receipt_email":"%s"}}}
                """.formatted(eventId, eventType, piId, amount, currency, customer).trim();
    }

    private static Instant randomTimeOutsideWindow(
            Random rng, Instant now, Instant outageStart, Instant outageEnd, int maxHoursAgo
    ) {
        for (int tries = 0; tries < 20; tries++) {
            long minutesAgo = 15L + rng.nextInt(maxHoursAgo * 60);
            Instant candidate = now.minus(Duration.ofMinutes(minutesAgo));
            if (candidate.isBefore(outageStart) || candidate.isAfter(outageEnd)) {
                return candidate;
            }
        }
        return now.minus(Duration.ofHours(3));
    }

    private static UUID fixedUuid(Random rng) {
        byte[] bytes = new byte[16];
        rng.nextBytes(bytes);
        bytes[6] = (byte) ((bytes[6] & 0x0f) | 0x40);
        bytes[8] = (byte) ((bytes[8] & 0x3f) | 0x80);
        long msb = 0;
        long lsb = 0;
        for (int i = 0; i < 8; i++) {
            msb = (msb << 8) | (bytes[i] & 0xff);
        }
        for (int i = 8; i < 16; i++) {
            lsb = (lsb << 8) | (bytes[i] & 0xff);
        }
        return new UUID(msb, lsb);
    }

    private static String randomHex(Random rng, int length) {
        char[] chars = "0123456789abcdef".toCharArray();
        StringBuilder sb = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            sb.append(chars[rng.nextInt(chars.length)]);
        }
        return sb.toString();
    }
}
