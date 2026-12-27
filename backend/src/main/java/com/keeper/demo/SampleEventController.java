package com.keeper.demo;

import com.keeper.ingest.IngestResponse;
import com.keeper.ingest.IngestService;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class SampleEventController {

    private final JdbcTemplate jdbcTemplate;
    private final IngestService ingestService;

    public SampleEventController(JdbcTemplate jdbcTemplate, IngestService ingestService) {
        this.jdbcTemplate = jdbcTemplate;
        this.ingestService = ingestService;
    }

    public record SampleRequest(String sourceSlug, String preset) {
    }

    @PostMapping("/api/demo/sample")
    public ResponseEntity<?> sendSample(@RequestBody SampleRequest request) {
        if (request == null || request.sourceSlug() == null || request.sourceSlug().isBlank()) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(Map.of("error", "sourceSlug is required"));
        }

        List<String> tokens = jdbcTemplate.query(
                "SELECT ingest_token FROM sources WHERE slug = ? AND is_active = TRUE",
                (rs, rowNum) -> rs.getString("ingest_token"),
                request.sourceSlug().trim()
        );
        if (tokens.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("error", "Source not found"));
        }

        SamplePayloadBuilder.BuiltSample sample;
        try {
            sample = SamplePayloadBuilder.build(request.sourceSlug().trim(), request.preset());
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(Map.of("error", e.getMessage()));
        }

        Map<String, Object> headers = new LinkedHashMap<>();
        headers.put("content-type", "invalid_json".equalsIgnoreCase(request.preset())
                ? "text/plain"
                : "application/json");
        headers.put("x-keeper-sample", "true");
        headers.put("idempotency-key", sample.idempotencyKey());
        if (sample.eventTypeHeader() != null) {
            headers.put("x-keeper-event-type", sample.eventTypeHeader());
        }

        IngestResponse response = ingestService.ingest(
                request.sourceSlug().trim(),
                tokens.getFirst(),
                headers,
                sample.payloadRaw(),
                sample.eventTypeHeader(),
                sample.idempotencyKey()
        );
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(response);
    }
}
