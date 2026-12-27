package com.keeper.ingest;

import com.fasterxml.jackson.databind.JsonNode;

public final class EventMetadataExtractor {

    private EventMetadataExtractor() {
    }

    public static String extractEventType(JsonNode payload, String eventTypeHeader) {
        if (payload != null && payload.isObject()) {
            JsonNode typeNode = payload.get("type");
            if (typeNode != null && typeNode.isTextual()) {
                String value = typeNode.asText().trim();
                if (!value.isEmpty()) {
                    return value;
                }
            }
        }
        String header = trimToNull(eventTypeHeader);
        return header != null ? header : "unknown";
    }

    public static String extractExternalEventId(JsonNode payload, String idempotencyKeyHeader) {
        String header = trimToNull(idempotencyKeyHeader);
        if (header != null) {
            return header;
        }
        if (payload != null && payload.isObject()) {
            JsonNode idNode = payload.get("id");
            if (idNode != null) {
                if (idNode.isTextual()) {
                    return trimToNull(idNode.asText());
                }
                if (idNode.isNumber()) {
                    return idNode.asText();
                }
            }
        }
        return null;
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
