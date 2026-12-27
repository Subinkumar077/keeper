package com.keeper.api;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class SummaryRepository {

    private final JdbcClient jdbcClient;

    public SummaryRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public ApiDtos.SummaryResponse getSummary(int windowHours) {
        Instant cutoff = Instant.now().minus(windowHours, ChronoUnit.HOURS);
        Timestamp cutoffTs = Timestamp.from(cutoff);

        long eventsReceived = jdbcClient.sql("SELECT COUNT(*) FROM events WHERE received_at >= :cutoff")
                .param("cutoff", cutoffTs)
                .query(Long.class)
                .single();

        String lastEventAt = jdbcClient.sql("SELECT MAX(received_at) FROM events")
                .query((rs, rowNum) -> iso(rs.getTimestamp(1)))
                .single();

        var counts = jdbcClient.sql("""
                SELECT
                    COUNT(*) FILTER (WHERE del.status = 'succeeded') AS succeeded,
                    COUNT(*) FILTER (
                        WHERE del.status = 'failed'
                          AND NOT EXISTS (
                              SELECT 1 FROM deliveries c
                              WHERE c.replayed_from_delivery_id = del.id
                                AND c.status = 'succeeded'
                          )
                    ) AS failed_unrecovered,
                    COUNT(*) FILTER (WHERE del.status = 'retrying') AS retrying,
                    COUNT(*) FILTER (WHERE del.status = 'in_flight') AS in_flight
                FROM deliveries del
                WHERE del.created_at >= :cutoff
                """)
                .param("cutoff", cutoffTs)
                .query((rs, rowNum) -> new long[]{
                        rs.getLong("succeeded"),
                        rs.getLong("failed_unrecovered"),
                        rs.getLong("retrying"),
                        rs.getLong("in_flight")
                })
                .single();

        List<ApiDtos.NeedsAttentionItem> needsAttention = jdbcClient.sql("""
                SELECT
                    d.id AS destination_id,
                    d.slug AS destination_slug,
                    d.name AS destination_name,
                    d.is_paused,
                    COUNT(*) FILTER (
                        WHERE del.status = 'failed'
                          AND NOT EXISTS (
                              SELECT 1 FROM deliveries c
                              WHERE c.replayed_from_delivery_id = del.id
                                AND c.status = 'succeeded'
                          )
                    ) AS failed_count,
                    COUNT(*) FILTER (WHERE del.status = 'retrying') AS retrying_count,
                    MAX(del.last_attempted_at) FILTER (
                        WHERE del.status IN ('failed', 'retrying')
                          AND NOT (
                              del.status = 'failed'
                              AND EXISTS (
                                  SELECT 1 FROM deliveries c
                                  WHERE c.replayed_from_delivery_id = del.id
                                    AND c.status = 'succeeded'
                              )
                          )
                    ) AS last_failure_at
                FROM destinations d
                JOIN deliveries del ON del.destination_id = d.id
                WHERE del.created_at >= :cutoff
                GROUP BY d.id, d.slug, d.name, d.is_paused
                HAVING COUNT(*) FILTER (
                        WHERE del.status = 'failed'
                          AND NOT EXISTS (
                              SELECT 1 FROM deliveries c
                              WHERE c.replayed_from_delivery_id = del.id
                                AND c.status = 'succeeded'
                          )
                    ) > 0
                    OR COUNT(*) FILTER (WHERE del.status = 'retrying') > 0
                ORDER BY failed_count DESC, retrying_count DESC, d.name ASC
                """)
                .param("cutoff", cutoffTs)
                .query((rs, rowNum) -> new ApiDtos.NeedsAttentionItem(
                        rs.getObject("destination_id", UUID.class),
                        rs.getString("destination_slug"),
                        rs.getString("destination_name"),
                        rs.getLong("failed_count"),
                        rs.getLong("retrying_count"),
                        iso(rs.getTimestamp("last_failure_at")),
                        rs.getBoolean("is_paused")
                ))
                .list();

        return new ApiDtos.SummaryResponse(
                windowHours,
                eventsReceived,
                counts[0],
                counts[1],
                counts[2],
                counts[3],
                lastEventAt,
                needsAttention
        );
    }

    private static String iso(Timestamp ts) {
        return ts == null ? null : ts.toInstant().toString();
    }
}
