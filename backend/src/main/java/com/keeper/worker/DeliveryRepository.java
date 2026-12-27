package com.keeper.worker;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class DeliveryRepository {

    private final JdbcTemplate jdbcTemplate;

    public DeliveryRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public record ExpiredLeaseRow(
            UUID id,
            int attemptCount,
            int maxAttempts,
            UUID leaseToken,
            Instant lockedAt
    ) {
    }

    @Transactional
    public List<ClaimedDelivery> claimBatch(String workerId, int limit, int leaseSeconds) {
        if (limit <= 0) {
            return List.of();
        }
        return jdbcTemplate.query(
                """
                WITH in_flight_counts AS (
                    SELECT destination_id, COUNT(*)::int AS active_count
                    FROM deliveries
                    WHERE status = 'in_flight'
                      AND lease_expires_at > now()
                    GROUP BY destination_id
                ),
                ranked AS (
                    SELECT
                        del.id,
                        del.next_attempt_at,
                        ROW_NUMBER() OVER (
                            PARTITION BY del.destination_id
                            ORDER BY del.next_attempt_at ASC, del.created_at ASC
                        ) AS rn,
                        GREATEST(dest.max_in_flight - COALESCE(ifc.active_count, 0), 0) AS available_slots
                    FROM deliveries del
                    JOIN destinations dest ON dest.id = del.destination_id
                    LEFT JOIN in_flight_counts ifc ON ifc.destination_id = del.destination_id
                    WHERE del.status IN ('pending', 'retrying')
                      AND del.next_attempt_at <= now()
                      AND dest.is_paused = FALSE
                ),
                to_claim AS (
                    SELECT del.id
                    FROM deliveries del
                    JOIN ranked r ON r.id = del.id
                    WHERE r.rn <= r.available_slots
                    ORDER BY r.next_attempt_at ASC
                    LIMIT ?
                    FOR UPDATE OF del SKIP LOCKED
                )
                UPDATE deliveries del
                SET status           = 'in_flight',
                    attempt_count    = del.attempt_count + 1,
                    locked_by        = ?,
                    locked_at        = now(),
                    lease_expires_at = now() + make_interval(secs => GREATEST(CEIL(dest.timeout_ms / 1000.0)::int + 15, ?)),
                    lease_token      = gen_random_uuid(),
                    updated_at       = now()
                FROM to_claim tc,
                     destinations dest,
                     events e,
                     sources s
                WHERE del.id = tc.id
                  AND dest.id = del.destination_id
                  AND e.id = del.event_id
                  AND s.id = e.source_id
                RETURNING
                    del.id,
                    del.event_id,
                    del.destination_id,
                    del.attempt_count,
                    del.max_attempts,
                    del.lease_token,
                    s.slug AS source_slug,
                    e.event_type,
                    e.payload_raw,
                    e.headers_json::text AS headers_json,
                    dest.slug AS destination_slug,
                    dest.target_url,
                    dest.kind,
                    dest.signing_secret,
                    dest.timeout_ms,
                    dest.sim_mode,
                    dest.sim_status_code,
                    dest.sim_delay_ms
                """,
                (rs, rowNum) -> new ClaimedDelivery(
                        rs.getObject("id", UUID.class),
                        rs.getObject("event_id", UUID.class),
                        rs.getObject("destination_id", UUID.class),
                        rs.getInt("attempt_count"),
                        rs.getInt("max_attempts"),
                        rs.getObject("lease_token", UUID.class),
                        rs.getString("source_slug"),
                        rs.getString("event_type"),
                        rs.getString("payload_raw"),
                        rs.getString("headers_json"),
                        rs.getString("destination_slug"),
                        rs.getString("target_url"),
                        rs.getString("kind"),
                        rs.getString("signing_secret"),
                        rs.getInt("timeout_ms"),
                        rs.getString("sim_mode"),
                        rs.getInt("sim_status_code"),
                        rs.getInt("sim_delay_ms")
                ),
                limit,
                workerId,
                leaseSeconds
        );
    }

    @Transactional
    public boolean recordOutcome(
            ClaimedDelivery delivery,
            DeliveryExecutionResult result,
            long baseSeconds,
            long maxSeconds,
            double jitter
    ) {
        var cls = result.classification();
        String newStatus;
        Timestamp nextAttemptAt;
        Timestamp completedAt;

        if (cls.succeeded()) {
            newStatus = "succeeded";
            nextAttemptAt = Timestamp.from(result.finishedAt());
            completedAt = Timestamp.from(result.finishedAt());
        } else if (cls.retryable() && delivery.attemptCount() < delivery.maxAttempts()) {
            newStatus = "retrying";
            double delaySeconds = RetryPolicy.computeDelaySeconds(
                    delivery.attemptCount(),
                    baseSeconds,
                    maxSeconds,
                    jitter,
                    cls.retryAfterSeconds()
            );
            long delayMillis = Math.round(delaySeconds * 1000.0);
            nextAttemptAt = Timestamp.from(result.finishedAt().plusMillis(delayMillis));
            completedAt = null;
        } else {
            newStatus = "failed";
            nextAttemptAt = Timestamp.from(result.finishedAt());
            completedAt = Timestamp.from(result.finishedAt());
        }

        int updated = jdbcTemplate.update(
                """
                UPDATE deliveries
                SET status            = ?,
                    next_attempt_at   = ?,
                    completed_at      = ?,
                    last_http_status  = ?,
                    last_error        = ?,
                    last_duration_ms  = ?,
                    last_attempted_at = ?,
                    locked_by         = NULL,
                    locked_at         = NULL,
                    lease_expires_at  = NULL,
                    lease_token       = NULL,
                    updated_at        = now()
                WHERE id = ?
                  AND status = 'in_flight'
                  AND lease_token = ?
                """,
                newStatus,
                nextAttemptAt,
                completedAt,
                result.httpStatus(),
                cls.errorMessage(),
                result.durationMs(),
                Timestamp.from(result.finishedAt()),
                delivery.id(),
                delivery.leaseToken()
        );

        if (updated == 0) {
            return false;
        }

        jdbcTemplate.update(
                """
                INSERT INTO delivery_attempts (
                    id, delivery_id, attempt_number, started_at, finished_at,
                    duration_ms, http_status, response_snippet, error_message, outcome
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                UUID.randomUUID(),
                delivery.id(),
                delivery.attemptCount(),
                Timestamp.from(result.startedAt()),
                Timestamp.from(result.finishedAt()),
                result.durationMs(),
                result.httpStatus(),
                result.responseSnippet(),
                cls.errorMessage(),
                cls.outcome()
        );

        return true;
    }

    public List<ExpiredLeaseRow> findExpiredLeases() {
        return jdbcTemplate.query(
                """
                SELECT id, attempt_count, max_attempts, lease_token, locked_at
                FROM deliveries
                WHERE status = 'in_flight'
                  AND lease_expires_at < now()
                ORDER BY lease_expires_at ASC
                LIMIT 100
                """,
                (rs, rowNum) -> {
                    Timestamp lockedAtTs = rs.getTimestamp("locked_at");
                    return new ExpiredLeaseRow(
                            rs.getObject("id", UUID.class),
                            rs.getInt("attempt_count"),
                            rs.getInt("max_attempts"),
                            rs.getObject("lease_token", UUID.class),
                            lockedAtTs != null ? lockedAtTs.toInstant() : Instant.now()
                    );
                }
        );
    }

    @Transactional
    public boolean reapLease(
            ExpiredLeaseRow row,
            long baseSeconds,
            long maxSeconds,
            double jitter
    ) {
        Instant now = Instant.now();
        int durationMs = (int) Math.max(0L, now.toEpochMilli() - row.lockedAt().toEpochMilli());
        boolean retry = row.attemptCount() < row.maxAttempts();
        String newStatus = retry ? "retrying" : "failed";
        Timestamp nextAttemptAt;
        Timestamp completedAt;

        if (retry) {
            double delaySeconds = RetryPolicy.computeDelaySeconds(
                    row.attemptCount(),
                    baseSeconds,
                    maxSeconds,
                    jitter,
                    null
            );
            nextAttemptAt = Timestamp.from(now.plusMillis(Math.round(delaySeconds * 1000.0)));
            completedAt = null;
        } else {
            nextAttemptAt = Timestamp.from(now);
            completedAt = Timestamp.from(now);
        }

        int updated = jdbcTemplate.update(
                """
                UPDATE deliveries
                SET status            = ?,
                    next_attempt_at   = ?,
                    completed_at      = ?,
                    last_error        = 'lease expired',
                    last_duration_ms  = ?,
                    last_attempted_at = ?,
                    locked_by         = NULL,
                    locked_at         = NULL,
                    lease_expires_at  = NULL,
                    lease_token       = NULL,
                    updated_at        = now()
                WHERE id = ?
                  AND status = 'in_flight'
                  AND lease_token = ?
                """,
                newStatus,
                nextAttemptAt,
                completedAt,
                durationMs,
                Timestamp.from(now),
                row.id(),
                row.leaseToken()
        );

        if (updated == 0) {
            return false;
        }

        jdbcTemplate.update(
                """
                INSERT INTO delivery_attempts (
                    id, delivery_id, attempt_number, started_at, finished_at,
                    duration_ms, http_status, response_snippet, error_message, outcome
                )
                VALUES (?, ?, ?, ?, ?, ?, NULL, NULL, 'lease expired', ?)
                """,
                UUID.randomUUID(),
                row.id(),
                row.attemptCount(),
                Timestamp.from(row.lockedAt()),
                Timestamp.from(now),
                durationMs,
                AttemptOutcome.RECOVERED_FROM_LEASE
        );

        return true;
    }
}
