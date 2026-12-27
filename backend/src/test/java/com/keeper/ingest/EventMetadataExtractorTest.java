package com.keeper.ingest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

class EventMetadataExtractorTest {

    private final ObjectMapper mapper = new ObjectMapper();

    private JsonNode parse(String json) throws Exception {
        return mapper.readTree(json);
    }

    @Test
    void eventTypePrefersPayloadStringType() throws Exception {
        JsonNode payload = parse("""
                {"type": "payment_intent.succeeded"}
                """);
        assertEquals(
                "payment_intent.succeeded",
                EventMetadataExtractor.extractEventType(payload, "header.type")
        );
    }

    @Test
    void eventTypeFallsBackToHeaderWhenMissingOrNotString() throws Exception {
        assertEquals(
                "order.paid",
                EventMetadataExtractor.extractEventType(parse("{\"type\": 123}"), "order.paid")
        );
        assertEquals(
                "custom.event",
                EventMetadataExtractor.extractEventType(null, "custom.event")
        );
    }

    @Test
    void eventTypeFallsBackToUnknown() {
        assertEquals("unknown", EventMetadataExtractor.extractEventType(null, "  "));
        assertEquals("unknown", EventMetadataExtractor.extractEventType(null, null));
    }

    @Test
    void externalEventIdPrefersIdempotencyKeyHeader() throws Exception {
        JsonNode payload = parse("""
                {"id": "evt_from_payload"}
                """);
        assertEquals(
                "idem_from_header",
                EventMetadataExtractor.extractExternalEventId(payload, "idem_from_header")
        );
    }

    @Test
    void externalEventIdReadsPayloadStringOrNumber() throws Exception {
        assertEquals(
                "evt_123",
                EventMetadataExtractor.extractExternalEventId(parse("{\"id\": \"evt_123\"}"), null)
        );
        assertEquals(
                "987654",
                EventMetadataExtractor.extractExternalEventId(parse("{\"id\": 987654}"), " ")
        );
    }

    @Test
    void externalEventIdReturnsNullWhenMissing() throws Exception {
        assertNull(EventMetadataExtractor.extractExternalEventId(parse("{\"id\": true}"), null));
        assertNull(EventMetadataExtractor.extractExternalEventId(parse("{}"), null));
        assertNull(EventMetadataExtractor.extractExternalEventId(null, null));
    }
}
