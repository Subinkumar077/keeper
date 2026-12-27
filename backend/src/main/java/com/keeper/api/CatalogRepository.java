package com.keeper.api;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class CatalogRepository {

    private final JdbcClient jdbcClient;

    public CatalogRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    public List<ApiDtos.DestinationView> listDestinations() {
        Timestamp cutoff = Timestamp.from(Instant.now().minus(24, ChronoUnit.HOURS));
        return jdbcClient.sql("""
                SELECT
                    d.id, d.slug, d.name, d.kind, d.target_url,
                    d.max_attempts, d.timeout_ms, d.max_in_flight, d.is_paused,
                    d.sim_mode, d.sim_status_code, d.sim_delay_ms,
                    d.created_at, d.updated_at,
                    COUNT(del.id) FILTER (WHERE del.status = 'pending') AS pending_cnt,
                    COUNT(del.id) FILTER (WHERE del.status = 'in_flight') AS in_flight_cnt,
                    COUNT(del.id) FILTER (WHERE del.status = 'retrying') AS retrying_cnt,
                    COUNT(del.id) FILTER (
                        WHERE del.status = 'failed'
                          AND NOT EXISTS (
                              SELECT 1 FROM deliveries c
                              WHERE c.replayed_from_delivery_id = del.id
                                AND c.status = 'succeeded'
                          )
                    ) AS failed_unrec_cnt,
                    COUNT(del.id) FILTER (
                        WHERE del.status = 'succeeded'
                          AND del.created_at >= :cutoff
                    ) AS succeeded_window_cnt
                FROM destinations d
                LEFT JOIN deliveries del ON del.destination_id = d.id
                GROUP BY d.id
                ORDER BY d.slug ASC
                """)
                .param("cutoff", cutoff)
                .query((rs, rowNum) -> new ApiDtos.DestinationView(
                        rs.getObject("id", UUID.class),
                        rs.getString("slug"),
                        rs.getString("name"),
                        rs.getString("kind"),
                        rs.getString("target_url"),
                        rs.getInt("max_attempts"),
                        rs.getInt("timeout_ms"),
                        rs.getInt("max_in_flight"),
                        rs.getBoolean("is_paused"),
                        rs.getString("sim_mode"),
                        rs.getInt("sim_status_code"),
                        rs.getInt("sim_delay_ms"),
                        iso(rs.getTimestamp("created_at")),
                        iso(rs.getTimestamp("updated_at")),
                        new ApiDtos.DestinationCounts(
                                rs.getLong("pending_cnt"),
                                rs.getLong("in_flight_cnt"),
                                rs.getLong("retrying_cnt"),
                                rs.getLong("failed_unrec_cnt"),
                                rs.getLong("succeeded_window_cnt")
                        )
                ))
                .list();
    }

    @Transactional
    public ApiDtos.DestinationView patchDestination(
            UUID id,
            ApiDtos.DestinationPatchRequest req,
            boolean allowRealTargets
    ) {
        String kind = jdbcClient.sql("SELECT kind FROM destinations WHERE id = :id")
                .param("id", id)
                .query(String.class)
                .optional()
                .orElseThrow(() -> ApiException.notFound("Destination not found"));

        QueryValidation.validateDestinationPatch(req, kind, allowRealTargets);

        List<String> sets = new ArrayList<>();
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("id", id);

        if (req.name() != null && !req.name().isBlank()) {
            sets.add("name = :name");
            params.put("name", req.name().trim());
        }
        if (req.isPaused() != null) {
            sets.add("is_paused = :isPaused");
            params.put("isPaused", req.isPaused());
        }
        if (req.simMode() != null) {
            sets.add("sim_mode = :simMode");
            params.put("simMode", req.simMode().trim().toLowerCase());
        }
        if (req.simStatusCode() != null) {
            sets.add("sim_status_code = :simStatusCode");
            params.put("simStatusCode", req.simStatusCode());
        }
        if (req.simDelayMs() != null) {
            sets.add("sim_delay_ms = :simDelayMs");
            params.put("simDelayMs", req.simDelayMs());
        }
        if (req.maxAttempts() != null) {
            sets.add("max_attempts = :maxAttempts");
            params.put("maxAttempts", req.maxAttempts());
        }
        if (req.timeoutMs() != null) {
            sets.add("timeout_ms = :timeoutMs");
            params.put("timeoutMs", req.timeoutMs());
        }
        if (req.maxInFlight() != null) {
            sets.add("max_in_flight = :maxInFlight");
            params.put("maxInFlight", req.maxInFlight());
        }
        if (req.targetUrl() != null && !req.targetUrl().isBlank()) {
            sets.add("target_url = :targetUrl");
            params.put("targetUrl", req.targetUrl().trim());
        }

        if (!sets.isEmpty()) {
            sets.add("updated_at = now()");
            String sql = "UPDATE destinations SET " + String.join(", ", sets) + " WHERE id = :id";
            var spec = jdbcClient.sql(sql);
            for (var entry : params.entrySet()) {
                spec = spec.param(entry.getKey(), entry.getValue());
            }
            spec.update();
        }

        return listDestinations().stream()
                .filter(d -> d.id().equals(id))
                .findFirst()
                .orElseThrow(() -> ApiException.notFound("Destination not found"));
    }

    public List<ApiDtos.SourceView> listSources() {
        record RawSource(UUID id, String slug, String name, boolean isActive, String ingestToken) {
        }
        List<RawSource> sources = jdbcClient.sql("""
                SELECT id, slug, name, is_active, ingest_token
                FROM sources
                ORDER BY slug ASC
                """)
                .query((rs, rowNum) -> new RawSource(
                        rs.getObject("id", UUID.class),
                        rs.getString("slug"),
                        rs.getString("name"),
                        rs.getBoolean("is_active"),
                        rs.getString("ingest_token")
                ))
                .list();

        Map<UUID, List<ApiDtos.SourceSubscription>> subsBySource = new LinkedHashMap<>();
        jdbcClient.sql("""
                SELECT
                    s.source_id,
                    d.slug AS destination_slug,
                    d.name AS destination_name,
                    s.event_type_filter,
                    s.is_active
                FROM subscriptions s
                JOIN destinations d ON d.id = s.destination_id
                ORDER BY d.slug ASC
                """)
                .query(rs -> {
                    UUID sourceId = rs.getObject("source_id", UUID.class);
                    subsBySource.computeIfAbsent(sourceId, k -> new ArrayList<>())
                            .add(new ApiDtos.SourceSubscription(
                                    rs.getString("destination_slug"),
                                    rs.getString("destination_name"),
                                    rs.getString("event_type_filter"),
                                    rs.getBoolean("is_active")
                            ));
                });

        return sources.stream()
                .map(s -> new ApiDtos.SourceView(
                        s.id(),
                        s.slug(),
                        s.name(),
                        s.isActive(),
                        s.ingestToken(),
                        subsBySource.getOrDefault(s.id(), List.of())
                ))
                .toList();
    }

    private static String iso(Timestamp ts) {
        return ts == null ? null : ts.toInstant().toString();
    }
}
