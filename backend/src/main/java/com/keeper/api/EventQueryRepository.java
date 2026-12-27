package com.keeper.api;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class EventQueryRepository {

    private static final int MAX_REPLAY_PER_CALL = 500;

    private final JdbcClient jdbcClient;
    private final ObjectMapper objectMapper;

    public EventQueryRepository(JdbcClient jdbcClient, ObjectMapper objectMapper) {
        this.jdbcClient = jdbcClient;
        this.objectMapper = objectMapper;
    }

    public ApiDtos.EventsPageResponse listEvents(
            String status,
            String sourceSlug,
            String destinationSlug,
            String q,
            Instant from,
            Instant to,
            int limit,
            QueryValidation.EventCursor cursor
    ) {
        StringBuilder sql = new StringBuilder("""
                WITH delivery_state AS (
                    SELECT
                        del.id,
                        del.event_id,
                        del.destination_id,
                        d.slug AS destination_slug,
                        d.name AS destination_name,
                        del.status,
                        del.created_at,
                        (del.status = 'failed' AND EXISTS (
                            SELECT 1 FROM deliveries c
                            WHERE c.replayed_from_delivery_id = del.id
                              AND c.status = 'succeeded'
                        )) AS recovered
                    FROM deliveries del
                    JOIN destinations d ON d.id = del.destination_id
                ),
                event_stats AS (
                    SELECT
                        e.id,
                        s.slug AS source_slug,
                        s.name AS source_name,
                        e.event_type,
                        e.summary_ref,
                        e.external_event_id,
                        e.received_at,
                        octet_length(e.payload_raw) AS payload_bytes,
                        COUNT(ds.id)::int AS total_deliveries,
                        COUNT(ds.id) FILTER (WHERE ds.status = 'succeeded')::int AS succeeded_cnt,
                        COUNT(ds.id) FILTER (WHERE ds.status = 'failed' AND NOT ds.recovered)::int AS failed_unrec_cnt,
                        COUNT(ds.id) FILTER (WHERE ds.recovered)::int AS recovered_cnt,
                        COUNT(ds.id) FILTER (WHERE ds.status = 'retrying')::int AS retrying_cnt,
                        COUNT(ds.id) FILTER (WHERE ds.status = 'pending')::int AS pending_cnt,
                        COUNT(ds.id) FILTER (WHERE ds.status = 'in_flight')::int AS in_flight_cnt,
                        CASE
                            WHEN COUNT(ds.id) = 0 THEN 'no_destinations'
                            WHEN COUNT(ds.id) FILTER (WHERE ds.status = 'failed' AND NOT ds.recovered) > 0 THEN 'needs_attention'
                            WHEN COUNT(ds.id) FILTER (WHERE ds.status IN ('pending', 'in_flight', 'retrying')) > 0 THEN 'recovering'
                            ELSE 'delivered'
                        END AS derived_status
                    FROM events e
                    JOIN sources s ON s.id = e.source_id
                    LEFT JOIN delivery_state ds ON ds.event_id = e.id
                    WHERE 1 = 1
                """);

        Map<String, Object> params = new LinkedHashMap<>();

        if (sourceSlug != null && !sourceSlug.isBlank()) {
            sql.append(" AND s.slug = :sourceSlug ");
            params.put("sourceSlug", sourceSlug.trim());
        }
        if (destinationSlug != null && !destinationSlug.isBlank()) {
            sql.append("""
                     AND EXISTS (
                         SELECT 1 FROM deliveries dx
                         JOIN destinations dd ON dd.id = dx.destination_id
                         WHERE dx.event_id = e.id AND dd.slug = :destinationSlug
                     )
                    """);
            params.put("destinationSlug", destinationSlug.trim());
        }
        if (q != null && !q.isBlank()) {
            sql.append("""
                     AND (
                         e.event_type ILIKE :q
                         OR COALESCE(e.summary_ref, '') ILIKE :q
                         OR COALESCE(e.external_event_id, '') ILIKE :q
                     )
                    """);
            params.put("q", "%" + q.trim() + "%");
        }
        if (from != null) {
            sql.append(" AND e.received_at >= :fromTs ");
            params.put("fromTs", Timestamp.from(from));
        }
        if (to != null) {
            sql.append(" AND e.received_at <= :toTs ");
            params.put("toTs", Timestamp.from(to));
        }
        if (cursor != null) {
            sql.append(" AND (e.received_at, e.id) < (:cursorTs, :cursorId) ");
            params.put("cursorTs", Timestamp.from(cursor.receivedAt()));
            params.put("cursorId", cursor.id());
        }

        sql.append("""
                    GROUP BY e.id, s.slug, s.name
                )
                SELECT * FROM event_stats
                WHERE (:status = 'all' OR derived_status = :status)
                ORDER BY received_at DESC, id DESC
                LIMIT :limitPlusOne
                """);

        params.put("status", status);
        params.put("limitPlusOne", limit + 1);

        var spec = jdbcClient.sql(sql.toString());
        for (var entry : params.entrySet()) {
            spec = spec.param(entry.getKey(), entry.getValue());
        }

        record RawEventRow(
                UUID id,
                String sourceSlug,
                String sourceName,
                String eventType,
                String summaryRef,
                String externalEventId,
                Instant receivedAt,
                int payloadBytes,
                String status,
                ApiDtos.DeliveryCounts counts
        ) {
        }

        List<RawEventRow> rawRows = spec.query((rs, rowNum) -> new RawEventRow(
                rs.getObject("id", UUID.class),
                rs.getString("source_slug"),
                rs.getString("source_name"),
                rs.getString("event_type"),
                rs.getString("summary_ref"),
                rs.getString("external_event_id"),
                rs.getTimestamp("received_at").toInstant(),
                rs.getInt("payload_bytes"),
                rs.getString("derived_status"),
                new ApiDtos.DeliveryCounts(
                        rs.getInt("succeeded_cnt"),
                        rs.getInt("failed_unrec_cnt"),
                        rs.getInt("recovered_cnt"),
                        rs.getInt("retrying_cnt"),
                        rs.getInt("pending_cnt"),
                        rs.getInt("in_flight_cnt")
                )
        )).list();

        boolean hasMore = rawRows.size() > limit;
        if (hasMore) {
            rawRows = rawRows.subList(0, limit);
        }

        Map<UUID, List<ApiDtos.DestinationChip>> chipsByEvent = loadChips(
                rawRows.stream().map(RawEventRow::id).toList()
        );

        List<ApiDtos.EventListItem> items = rawRows.stream()
                .map(r -> new ApiDtos.EventListItem(
                        r.id(),
                        r.sourceSlug(),
                        r.sourceName(),
                        r.eventType(),
                        r.summaryRef(),
                        r.externalEventId(),
                        r.receivedAt().toString(),
                        r.payloadBytes(),
                        r.status(),
                        r.counts(),
                        chipsByEvent.getOrDefault(r.id(), List.of())
                ))
                .toList();

        String nextCursor = null;
        if (hasMore && !rawRows.isEmpty()) {
            RawEventRow last = rawRows.getLast();
            nextCursor = QueryValidation.encodeCursor(last.receivedAt(), last.id());
        }

        return new ApiDtos.EventsPageResponse(items, nextCursor);
    }

    private Map<UUID, List<ApiDtos.DestinationChip>> loadChips(List<UUID> eventIds) {
        if (eventIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, List<ApiDtos.DestinationChip>> map = new LinkedHashMap<>();
        jdbcClient.sql("""
                SELECT
                    del.event_id,
                    d.slug AS destination_slug,
                    d.name AS destination_name,
                    del.status,
                    (del.status = 'failed' AND EXISTS (
                        SELECT 1 FROM deliveries c
                        WHERE c.replayed_from_delivery_id = del.id
                          AND c.status = 'succeeded'
                    )) AS recovered
                FROM deliveries del
                JOIN destinations d ON d.id = del.destination_id
                WHERE del.event_id IN (:eventIds)
                ORDER BY d.slug ASC, del.created_at DESC
                """)
                .param("eventIds", eventIds)
                .query(rs -> {
                    UUID eventId = rs.getObject("event_id", UUID.class);
                    map.computeIfAbsent(eventId, k -> new ArrayList<>())
                            .add(new ApiDtos.DestinationChip(
                                    rs.getString("destination_slug"),
                                    rs.getString("destination_name"),
                                    rs.getString("status"),
                                    rs.getBoolean("recovered")
                            ));
                });
        return map;
    }

    public ApiDtos.EventDetailResponse getEventDetail(UUID eventId) {
        var eventOpt = jdbcClient.sql("""
                SELECT
                    e.id,
                    s.slug AS source_slug,
                    s.name AS source_name,
                    e.event_type,
                    e.summary_ref,
                    e.external_event_id,
                    e.received_at,
                    e.headers_json::text AS headers_json,
                    e.payload_raw,
                    e.payload_json::text AS payload_json,
                    octet_length(e.payload_raw) AS payload_bytes
                FROM events e
                JOIN sources s ON s.id = e.source_id
                WHERE e.id = :eventId
                """)
                .param("eventId", eventId)
                .query((rs, rowNum) -> new ApiDtos.EventDetail(
                        rs.getObject("id", UUID.class),
                        rs.getString("source_slug"),
                        rs.getString("source_name"),
                        rs.getString("event_type"),
                        rs.getString("summary_ref"),
                        rs.getString("external_event_id"),
                        iso(rs.getTimestamp("received_at")),
                        parseHeaders(rs.getString("headers_json")),
                        rs.getString("payload_raw"),
                        parseJson(rs.getString("payload_json")),
                        rs.getInt("payload_bytes")
                ))
                .optional();

        ApiDtos.EventDetail event = eventOpt.orElseThrow(() -> ApiException.notFound("Event not found"));

        record RawDelivery(
                UUID id,
                UUID destinationId,
                String destinationSlug,
                String destinationName,
                String destinationKind,
                String simMode,
                Integer simDelayMs,
                String status,
                int attemptCount,
                int maxAttempts,
                String nextAttemptAt,
                String createdAt,
                String completedAt,
                Integer lastHttpStatus,
                String lastError,
                Integer lastDurationMs,
                String lastAttemptedAt,
                UUID replayedFromDeliveryId,
                UUID recoveredByDeliveryId
        ) {
        }

        List<RawDelivery> rawDeliveries = jdbcClient.sql("""
                SELECT
                    del.id,
                    del.destination_id,
                    d.slug AS destination_slug,
                    d.name AS destination_name,
                    d.kind AS destination_kind,
                    d.sim_mode,
                    d.sim_delay_ms,
                    del.status,
                    del.attempt_count,
                    del.max_attempts,
                    del.next_attempt_at,
                    del.created_at,
                    del.completed_at,
                    del.last_http_status,
                    del.last_error,
                    del.last_duration_ms,
                    del.last_attempted_at,
                    del.replayed_from_delivery_id,
                    (
                        SELECT c.id FROM deliveries c
                        WHERE c.replayed_from_delivery_id = del.id
                          AND c.status = 'succeeded'
                        ORDER BY c.completed_at ASC NULLS LAST, c.created_at ASC
                        LIMIT 1
                    ) AS recovered_by_id
                FROM deliveries del
                JOIN destinations d ON d.id = del.destination_id
                WHERE del.event_id = :eventId
                ORDER BY del.created_at ASC, d.slug ASC
                """)
                .param("eventId", eventId)
                .query((rs, rowNum) -> {
                    String kind = rs.getString("destination_kind");
                    boolean isSim = "simulated".equalsIgnoreCase(kind);
                    return new RawDelivery(
                            rs.getObject("id", UUID.class),
                            rs.getObject("destination_id", UUID.class),
                            rs.getString("destination_slug"),
                            rs.getString("destination_name"),
                            kind,
                            isSim ? rs.getString("sim_mode") : null,
                            isSim ? rs.getInt("sim_delay_ms") : null,
                            rs.getString("status"),
                            rs.getInt("attempt_count"),
                            rs.getInt("max_attempts"),
                            iso(rs.getTimestamp("next_attempt_at")),
                            iso(rs.getTimestamp("created_at")),
                            iso(rs.getTimestamp("completed_at")),
                            (Integer) rs.getObject("last_http_status"),
                            rs.getString("last_error"),
                            (Integer) rs.getObject("last_duration_ms"),
                            iso(rs.getTimestamp("last_attempted_at")),
                            rs.getObject("replayed_from_delivery_id", UUID.class),
                            rs.getObject("recovered_by_id", UUID.class)
                    );
                })
                .list();

        List<UUID> deliveryIds = rawDeliveries.stream().map(RawDelivery::id).toList();
        Map<UUID, List<ApiDtos.AttemptDetail>> attemptsMap = loadAttempts(deliveryIds);
        Map<UUID, List<UUID>> childrenMap = loadReplayChildren(deliveryIds);

        List<ApiDtos.DeliveryDetail> deliveries = rawDeliveries.stream()
                .map(d -> new ApiDtos.DeliveryDetail(
                        d.id(),
                        d.destinationId(),
                        d.destinationSlug(),
                        d.destinationName(),
                        d.destinationKind(),
                        d.simMode(),
                        d.simDelayMs(),
                        d.status(),
                        d.attemptCount(),
                        d.maxAttempts(),
                        d.nextAttemptAt(),
                        d.createdAt(),
                        d.completedAt(),
                        d.lastHttpStatus(),
                        d.lastError(),
                        d.lastDurationMs(),
                        d.lastAttemptedAt(),
                        d.replayedFromDeliveryId(),
                        "failed".equals(d.status()) && d.recoveredByDeliveryId() != null,
                        d.recoveredByDeliveryId(),
                        childrenMap.getOrDefault(d.id(), List.of()),
                        attemptsMap.getOrDefault(d.id(), List.of())
                ))
                .toList();

        return new ApiDtos.EventDetailResponse(event, deliveries);
    }

    @Transactional
    public ApiDtos.ReplayResponse replayEvent(UUID eventId, ApiDtos.ReplayRequest request) {
        Integer exists = jdbcClient.sql("SELECT COUNT(*) FROM events WHERE id = :eventId")
                .param("eventId", eventId)
                .query(Integer.class)
                .single();
        if (exists == null || exists == 0) {
            throw ApiException.notFound("Event not found");
        }

        boolean filterByIds = request != null && request.deliveryIds() != null && !request.deliveryIds().isEmpty();
        boolean filterBySlugs = request != null && request.destinationSlugs() != null && !request.destinationSlugs().isEmpty();

        StringBuilder sql = new StringBuilder("""
                SELECT
                    del.id,
                    del.destination_id,
                    dest.max_attempts,
                    del.status,
                    EXISTS (
                        SELECT 1 FROM deliveries c
                        WHERE c.replayed_from_delivery_id = del.id
                          AND c.status IN ('pending', 'in_flight', 'retrying', 'succeeded')
                    ) AS has_blocking_child
                FROM deliveries del
                JOIN destinations dest ON dest.id = del.destination_id
                WHERE del.event_id = :eventId
                """);

        Map<String, Object> params = new LinkedHashMap<>();
        params.put("eventId", eventId);

        if (filterByIds) {
            sql.append(" AND del.id IN (:deliveryIds) ");
            params.put("deliveryIds", request.deliveryIds());
        } else if (filterBySlugs) {
            sql.append(" AND dest.slug IN (:destinationSlugs) ");
            params.put("destinationSlugs", request.destinationSlugs());
        } else {
            sql.append(" AND del.status = 'failed' ");
        }

        sql.append(" ORDER BY del.created_at ASC ");

        var spec = jdbcClient.sql(sql.toString());
        for (var entry : params.entrySet()) {
            spec = spec.param(entry.getKey(), entry.getValue());
        }

        record Candidate(UUID id, UUID destinationId, int maxAttempts, String status, boolean hasBlockingChild) {
        }

        List<Candidate> candidates = spec.query((rs, rowNum) -> new Candidate(
                rs.getObject("id", UUID.class),
                rs.getObject("destination_id", UUID.class),
                rs.getInt("max_attempts"),
                rs.getString("status"),
                rs.getBoolean("has_blocking_child")
        )).list();

        List<UUID> newIds = new ArrayList<>();
        int skipped = 0;

        for (Candidate c : candidates) {
            if (!"failed".equals(c.status()) || c.hasBlockingChild() || newIds.size() >= MAX_REPLAY_PER_CALL) {
                skipped++;
                continue;
            }
            UUID newId = UUID.randomUUID();
            jdbcClient.sql("""
                    INSERT INTO deliveries (
                        id, event_id, destination_id, replayed_from_delivery_id,
                        status, attempt_count, max_attempts, next_attempt_at
                    )
                    VALUES (:id, :eventId, :destinationId, :parentId, 'pending', 0, :maxAttempts, now())
                    """)
                    .param("id", newId)
                    .param("eventId", eventId)
                    .param("destinationId", c.destinationId())
                    .param("parentId", c.id())
                    .param("maxAttempts", c.maxAttempts())
                    .update();
            newIds.add(newId);
        }

        if (newIds.isEmpty()) {
            throw ApiException.conflict("No eligible failed deliveries to replay");
        }

        return new ApiDtos.ReplayResponse(newIds.size(), skipped, newIds);
    }

    private Map<UUID, List<ApiDtos.AttemptDetail>> loadAttempts(List<UUID> deliveryIds) {
        if (deliveryIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, List<ApiDtos.AttemptDetail>> map = new LinkedHashMap<>();
        jdbcClient.sql("""
                SELECT
                    delivery_id, attempt_number, started_at, finished_at,
                    duration_ms, http_status, outcome, response_snippet, error_message
                FROM delivery_attempts
                WHERE delivery_id IN (:deliveryIds)
                ORDER BY delivery_id, attempt_number ASC
                """)
                .param("deliveryIds", deliveryIds)
                .query(rs -> {
                    UUID deliveryId = rs.getObject("delivery_id", UUID.class);
                    map.computeIfAbsent(deliveryId, k -> new ArrayList<>())
                            .add(new ApiDtos.AttemptDetail(
                                    rs.getInt("attempt_number"),
                                    iso(rs.getTimestamp("started_at")),
                                    iso(rs.getTimestamp("finished_at")),
                                    rs.getInt("duration_ms"),
                                    (Integer) rs.getObject("http_status"),
                                    rs.getString("outcome"),
                                    rs.getString("response_snippet"),
                                    rs.getString("error_message")
                            ));
                });
        return map;
    }

    private Map<UUID, List<UUID>> loadReplayChildren(List<UUID> deliveryIds) {
        if (deliveryIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, List<UUID>> map = new LinkedHashMap<>();
        jdbcClient.sql("""
                SELECT replayed_from_delivery_id, id
                FROM deliveries
                WHERE replayed_from_delivery_id IN (:deliveryIds)
                ORDER BY created_at ASC
                """)
                .param("deliveryIds", deliveryIds)
                .query(rs -> {
                    UUID parentId = rs.getObject("replayed_from_delivery_id", UUID.class);
                    map.computeIfAbsent(parentId, k -> new ArrayList<>())
                            .add(rs.getObject("id", UUID.class));
                });
        return map;
    }

    private Map<String, Object> parseHeaders(String headersJson) {
        if (headersJson == null || headersJson.isBlank()) {
            return Collections.emptyMap();
        }
        try {
            return objectMapper.readValue(headersJson, new TypeReference<>() {});
        } catch (Exception ignored) {
            return Collections.emptyMap();
        }
    }

    private JsonNode parseJson(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readTree(json);
        } catch (Exception ignored) {
            return null;
        }
    }

    private static String iso(Timestamp ts) {
        return ts == null ? null : ts.toInstant().toString();
    }
}
