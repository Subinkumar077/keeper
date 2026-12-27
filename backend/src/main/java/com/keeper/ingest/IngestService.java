package com.keeper.ingest;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class IngestService {

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    public IngestService(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
    }

    public static final class SourceNotFoundException extends RuntimeException {
        public SourceNotFoundException(String message) {
            super(message);
        }
    }

    public static final class InvalidTokenException extends RuntimeException {
        public InvalidTokenException(String message) {
            super(message);
        }
    }

    private record SourceRow(UUID id, String slug, String ingestToken) {
    }

    private record TargetDestination(UUID id, String slug, String name, int maxAttempts) {
    }

    @Transactional
    public IngestResponse ingest(
            String sourceSlug,
            String providedToken,
            Map<String, Object> headers,
            String payloadRaw,
            String eventTypeHeader,
            String idempotencyKeyHeader
    ) {
        SourceRow source = findActiveSource(sourceSlug);
        if (source == null) {
            throw new SourceNotFoundException("Source not found");
        }
        if (!tokensMatch(source.ingestToken(), providedToken)) {
            throw new InvalidTokenException("Invalid or missing ingest token");
        }

        JsonNode payloadJson = tryParseJson(payloadRaw);
        String eventType = EventMetadataExtractor.extractEventType(payloadJson, eventTypeHeader);
        String externalEventId = EventMetadataExtractor.extractExternalEventId(payloadJson, idempotencyKeyHeader);
        String summaryRef = SummaryRefExtractor.extract(source.slug(), payloadJson);

        String headersJson = serializeHeaders(headers);
        String payloadJsonString = payloadJson != null ? payloadRaw : null;

        UUID candidateEventId = UUID.randomUUID();
        int inserted = jdbcTemplate.update(
                """
                INSERT INTO events (
                    id, source_id, external_event_id, event_type, summary_ref,
                    headers_json, payload_raw, payload_json
                )
                VALUES (?, ?, ?, ?, ?, CAST(? AS jsonb), ?, CAST(? AS jsonb))
                ON CONFLICT (source_id, external_event_id)
                    WHERE external_event_id IS NOT NULL
                DO NOTHING
                """,
                candidateEventId,
                source.id(),
                externalEventId,
                eventType,
                summaryRef,
                headersJson,
                payloadRaw,
                payloadJsonString
        );

        if (inserted == 0 && externalEventId != null) {
            UUID existingEventId = jdbcTemplate.queryForObject(
                    "SELECT id FROM events WHERE source_id = ? AND external_event_id = ?",
                    UUID.class,
                    source.id(),
                    externalEventId
            );
            List<IngestResponse.DeliverySummary> existingDeliveries = findDeliveriesForEvent(existingEventId);
            return new IngestResponse(existingEventId, true, existingDeliveries);
        }

        List<TargetDestination> destinations = findSubscribedDestinations(source.id(), eventType);
        List<IngestResponse.DeliverySummary> created = new ArrayList<>(destinations.size());

        for (TargetDestination dest : destinations) {
            UUID deliveryId = UUID.randomUUID();
            jdbcTemplate.update(
                    """
                    INSERT INTO deliveries (
                        id, event_id, destination_id, status,
                        attempt_count, max_attempts, next_attempt_at
                    )
                    VALUES (?, ?, ?, 'pending', 0, ?, now())
                    """,
                    deliveryId,
                    candidateEventId,
                    dest.id(),
                    dest.maxAttempts()
            );
            created.add(new IngestResponse.DeliverySummary(
                    deliveryId,
                    dest.slug(),
                    dest.name(),
                    "pending"
            ));
        }

        return new IngestResponse(candidateEventId, false, created);
    }

    private SourceRow findActiveSource(String slug) {
        List<SourceRow> rows = jdbcTemplate.query(
                "SELECT id, slug, ingest_token FROM sources WHERE slug = ? AND is_active = TRUE",
                (rs, rowNum) -> new SourceRow(
                        rs.getObject("id", UUID.class),
                        rs.getString("slug"),
                        rs.getString("ingest_token")
                ),
                slug
        );
        return rows.isEmpty() ? null : rows.getFirst();
    }

    private List<TargetDestination> findSubscribedDestinations(UUID sourceId, String eventType) {
        return jdbcTemplate.query(
                """
                SELECT d.id, d.slug, d.name, d.max_attempts
                FROM subscriptions s
                JOIN destinations d ON d.id = s.destination_id
                WHERE s.source_id = ?
                  AND s.is_active = TRUE
                  AND (s.event_type_filter IS NULL OR s.event_type_filter = ?)
                ORDER BY d.slug ASC
                """,
                (rs, rowNum) -> new TargetDestination(
                        rs.getObject("id", UUID.class),
                        rs.getString("slug"),
                        rs.getString("name"),
                        rs.getInt("max_attempts")
                ),
                sourceId,
                eventType
        );
    }

    private List<IngestResponse.DeliverySummary> findDeliveriesForEvent(UUID eventId) {
        return jdbcTemplate.query(
                """
                SELECT del.id, d.slug, d.name, del.status
                FROM deliveries del
                JOIN destinations d ON d.id = del.destination_id
                WHERE del.event_id = ?
                ORDER BY del.created_at ASC, d.slug ASC
                """,
                (rs, rowNum) -> new IngestResponse.DeliverySummary(
                        rs.getObject("id", UUID.class),
                        rs.getString("slug"),
                        rs.getString("name"),
                        rs.getString("status")
                ),
                eventId
        );
    }

    private JsonNode tryParseJson(String raw) {
        try {
            return objectMapper.readTree(raw);
        } catch (Exception ignored) {
            return null;
        }
    }

    private String serializeHeaders(Map<String, Object> headers) {
        try {
            return objectMapper.writeValueAsString(headers);
        } catch (Exception ignored) {
            return "{}";
        }
    }

    private static boolean tokensMatch(String expected, String provided) {
        if (expected == null || provided == null || expected.isEmpty() || provided.isEmpty()) {
            return false;
        }
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                provided.getBytes(StandardCharsets.UTF_8)
        );
    }
}
