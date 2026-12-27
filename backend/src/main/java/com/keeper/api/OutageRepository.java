package com.keeper.api;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class OutageRepository {

    private static final int MAX_OUTAGE_ITEMS = 1000;
    private static final int MAX_REPLAY_PER_CALL = 500;

    private final JdbcClient jdbcClient;

    public OutageRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public ApiDtos.OutageResponse getOutage(
            String destinationSlug,
            Instant from,
            Instant to,
            boolean includeRecovered
    ) {
        if (destinationSlug == null || destinationSlug.isBlank()) {
            throw ApiException.badRequest("destinationSlug is required");
        }
        var destOpt = jdbcClient.sql("""
                SELECT id, slug, name, is_paused, sim_mode
                FROM destinations
                WHERE slug = :slug
                """)
                .param("slug", destinationSlug.trim())
                .query((rs, rowNum) -> new ApiDtos.OutageDestination(
                        rs.getObject("id", UUID.class),
                        rs.getString("slug"),
                        rs.getString("name"),
                        rs.getBoolean("is_paused"),
                        rs.getString("sim_mode")
                ))
                .optional();

        ApiDtos.OutageDestination destination = destOpt.orElseThrow(
                () -> ApiException.notFound("Destination not found")
        );

        Timestamp fromTs = Timestamp.from(from);
        Timestamp toTs = Timestamp.from(to);

        long stillFailingNow = jdbcClient.sql("""
                SELECT COUNT(*)
                FROM deliveries del
                WHERE del.destination_id = :destId
                  AND del.status = 'failed'
                  AND NOT EXISTS (
                      SELECT 1 FROM deliveries c
                      WHERE c.replayed_from_delivery_id = del.id
                        AND c.status = 'succeeded'
                  )
                """)
                .param("destId", destination.id())
                .query(Long.class)
                .single();

        List<ApiDtos.OutageBucket> buckets = jdbcClient.sql("""
                WITH windowed AS (
                    SELECT
                        date_trunc('hour', e.received_at AT TIME ZONE 'UTC') AT TIME ZONE 'UTC' AS bucket_start,
                        del.status,
                        (del.status = 'failed' AND EXISTS (
                            SELECT 1 FROM deliveries c
                            WHERE c.replayed_from_delivery_id = del.id
                              AND c.status = 'succeeded'
                        )) AS recovered
                    FROM deliveries del
                    JOIN events e ON e.id = del.event_id
                    WHERE del.destination_id = :destId
                      AND del.status IN ('failed', 'retrying')
                      AND e.received_at >= :fromTs
                      AND e.received_at <= :toTs
                )
                SELECT
                    bucket_start,
                    COUNT(*) FILTER (WHERE NOT recovered) AS failed_cnt,
                    COUNT(*) FILTER (WHERE recovered) AS recovered_cnt
                FROM windowed
                GROUP BY bucket_start
                HAVING COUNT(*) FILTER (WHERE NOT recovered) > 0
                    OR (:includeRecovered = TRUE AND COUNT(*) FILTER (WHERE recovered) > 0)
                ORDER BY bucket_start ASC
                """)
                .param("destId", destination.id())
                .param("fromTs", fromTs)
                .param("toTs", toTs)
                .param("includeRecovered", includeRecovered)
                .query((rs, rowNum) -> new ApiDtos.OutageBucket(
                        iso(rs.getTimestamp("bucket_start")),
                        rs.getLong("failed_cnt"),
                        rs.getLong("recovered_cnt")
                ))
                .list();

        List<ApiDtos.OutageItem> items = jdbcClient.sql("""
                WITH windowed AS (
                    SELECT
                        del.id AS delivery_id,
                        e.id AS event_id,
                        e.summary_ref,
                        e.event_type,
                        e.external_event_id,
                        e.received_at,
                        del.status,
                        del.attempt_count,
                        del.max_attempts,
                        del.last_http_status,
                        del.last_error,
                        (SELECT MIN(a.started_at) FROM delivery_attempts a WHERE a.delivery_id = del.id) AS first_attempt_at,
                        del.last_attempted_at,
                        (
                            SELECT MIN(c.completed_at) FROM deliveries c
                            WHERE c.replayed_from_delivery_id = del.id
                              AND c.status = 'succeeded'
                        ) AS recovered_at
                    FROM deliveries del
                    JOIN events e ON e.id = del.event_id
                    WHERE del.destination_id = :destId
                      AND del.status IN ('failed', 'retrying')
                      AND e.received_at >= :fromTs
                      AND e.received_at <= :toTs
                )
                SELECT *
                FROM windowed
                WHERE (:includeRecovered = TRUE OR recovered_at IS NULL)
                ORDER BY received_at ASC
                LIMIT :limit
                """)
                .param("destId", destination.id())
                .param("fromTs", fromTs)
                .param("toTs", toTs)
                .param("includeRecovered", includeRecovered)
                .param("limit", MAX_OUTAGE_ITEMS)
                .query((rs, rowNum) -> {
                    Timestamp recoveredAt = rs.getTimestamp("recovered_at");
                    return new ApiDtos.OutageItem(
                            rs.getObject("delivery_id", UUID.class),
                            rs.getObject("event_id", UUID.class),
                            rs.getString("summary_ref"),
                            rs.getString("event_type"),
                            rs.getString("external_event_id"),
                            iso(rs.getTimestamp("received_at")),
                            rs.getString("status"),
                            rs.getInt("attempt_count"),
                            rs.getInt("max_attempts"),
                            (Integer) rs.getObject("last_http_status"),
                            rs.getString("last_error"),
                            iso(rs.getTimestamp("first_attempt_at")),
                            iso(rs.getTimestamp("last_attempted_at")),
                            recoveredAt != null,
                            iso(recoveredAt)
                    );
                })
                .list();

        var totals = jdbcClient.sql("""
                SELECT
                    COUNT(*) FILTER (
                        WHERE NOT EXISTS (
                            SELECT 1 FROM deliveries c
                            WHERE c.replayed_from_delivery_id = del.id
                              AND c.status = 'succeeded'
                        )
                    )::int AS affected_cnt,
                    COUNT(*) FILTER (
                        WHERE del.status = 'failed'
                          AND EXISTS (
                              SELECT 1 FROM deliveries c
                              WHERE c.replayed_from_delivery_id = del.id
                                AND c.status = 'succeeded'
                          )
                    )::int AS recovered_cnt
                FROM deliveries del
                JOIN events e ON e.id = del.event_id
                WHERE del.destination_id = :destId
                  AND del.status IN ('failed', 'retrying')
                  AND e.received_at >= :fromTs
                  AND e.received_at <= :toTs
                """)
                .param("destId", destination.id())
                .param("fromTs", fromTs)
                .param("toTs", toTs)
                .query((rs, rowNum) -> new int[]{rs.getInt("affected_cnt"), rs.getInt("recovered_cnt")})
                .single();

        return new ApiDtos.OutageResponse(
                destination,
                from.toString(),
                to.toString(),
                totals[0],
                totals[1],
                stillFailingNow,
                buckets,
                items
        );
    }

    @Transactional
    public ApiDtos.OutageReplayResponse replayOutage(
            String destinationSlug,
            Instant from,
            Instant to
    ) {
        if (destinationSlug == null || destinationSlug.isBlank()) {
            throw ApiException.badRequest("destinationSlug is required");
        }
        var destOpt = jdbcClient.sql("SELECT id, max_attempts FROM destinations WHERE slug = :slug")
                .param("slug", destinationSlug.trim())
                .query((rs, rowNum) -> new Object[]{rs.getObject("id", UUID.class), rs.getInt("max_attempts")})
                .optional();

        Object[] dest = destOpt.orElseThrow(() -> ApiException.notFound("Destination not found"));
        UUID destId = (UUID) dest[0];
        int maxAttempts = (Integer) dest[1];

        record Candidate(UUID id, UUID eventId, boolean hasBlockingChild) {
        }

        List<Candidate> candidates = jdbcClient.sql("""
                SELECT
                    del.id,
                    del.event_id,
                    EXISTS (
                        SELECT 1 FROM deliveries c
                        WHERE c.replayed_from_delivery_id = del.id
                          AND c.status IN ('pending', 'in_flight', 'retrying', 'succeeded')
                    ) AS has_blocking_child
                FROM deliveries del
                JOIN events e ON e.id = del.event_id
                WHERE del.destination_id = :destId
                  AND del.status = 'failed'
                  AND e.received_at >= :fromTs
                  AND e.received_at <= :toTs
                ORDER BY e.received_at ASC
                """)
                .param("destId", destId)
                .param("fromTs", Timestamp.from(from))
                .param("toTs", Timestamp.from(to))
                .query((rs, rowNum) -> new Candidate(
                        rs.getObject("id", UUID.class),
                        rs.getObject("event_id", UUID.class),
                        rs.getBoolean("has_blocking_child")
                ))
                .list();

        int created = 0;
        int skipped = 0;
        for (Candidate c : candidates) {
            if (c.hasBlockingChild() || created >= MAX_REPLAY_PER_CALL) {
                skipped++;
                continue;
            }
            jdbcClient.sql("""
                    INSERT INTO deliveries (
                        id, event_id, destination_id, replayed_from_delivery_id,
                        status, attempt_count, max_attempts, next_attempt_at
                    )
                    VALUES (:id, :eventId, :destId, :parentId, 'pending', 0, :maxAttempts, now())
                    """)
                    .param("id", UUID.randomUUID())
                    .param("eventId", c.eventId())
                    .param("destId", destId)
                    .param("parentId", c.id())
                    .param("maxAttempts", maxAttempts)
                    .update();
            created++;
        }

        if (created == 0) {
            throw ApiException.conflict("No eligible failed deliveries to replay in this window");
        }

        return new ApiDtos.OutageReplayResponse(created, skipped);
    }

    private static String iso(Timestamp ts) {
        return ts == null ? null : ts.toInstant().toString();
    }
}
