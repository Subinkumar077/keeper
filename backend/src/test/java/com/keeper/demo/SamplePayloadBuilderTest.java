package com.keeper.demo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.keeper.ingest.EventMetadataExtractor;
import com.keeper.ingest.SummaryRefExtractor;
import org.junit.jupiter.api.Test;

class SamplePayloadBuilderTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void stripePaymentSucceededProducesValidJsonAndSummaryRef() throws Exception {
        var sample = SamplePayloadBuilder.build("stripe", "payment_succeeded");
        JsonNode node = mapper.readTree(sample.payloadRaw());
        assertEquals("payment_intent.succeeded", EventMetadataExtractor.extractEventType(node, sample.eventTypeHeader()));
        String ref = SummaryRefExtractor.extract("stripe", node);
        assertNotNull(ref);
        assertTrue(ref.startsWith("pi_3Q"));
    }

    @Test
    void stripePaymentFailedProducesValidJsonAndSummaryRef() throws Exception {
        var sample = SamplePayloadBuilder.build("stripe", "payment_failed");
        JsonNode node = mapper.readTree(sample.payloadRaw());
        assertEquals("payment_intent.payment_failed", EventMetadataExtractor.extractEventType(node, sample.eventTypeHeader()));
        String ref = SummaryRefExtractor.extract("stripe", node);
        assertNotNull(ref);
        assertTrue(ref.startsWith("pi_3Q"));
    }

    @Test
    void shopifyOrderCreatedProducesOrderNumberSummaryRef() throws Exception {
        var sample = SamplePayloadBuilder.build("shopify", "order_created");
        JsonNode node = mapper.readTree(sample.payloadRaw());
        assertEquals("orders/create", EventMetadataExtractor.extractEventType(node, sample.eventTypeHeader()));
        String ref = SummaryRefExtractor.extract("shopify", node);
        assertNotNull(ref);
        assertTrue(ref.matches("\\d+"));
    }

    @Test
    void githubPushProducesRepoAndShortSha() throws Exception {
        var sample = SamplePayloadBuilder.build("github", "push");
        JsonNode node = mapper.readTree(sample.payloadRaw());
        assertEquals("push", EventMetadataExtractor.extractEventType(node, sample.eventTypeHeader()));
        String ref = SummaryRefExtractor.extract("github", node);
        assertNotNull(ref);
        assertTrue(ref.matches("acme-store/checkout-api@[0-9a-f]{7}"));
    }

    @Test
    void unknownShapeProducesValidJsonAndNullSummaryRef() throws Exception {
        var sample = SamplePayloadBuilder.build("stripe", "unknown_shape");
        JsonNode node = mapper.readTree(sample.payloadRaw());
        assertNull(SummaryRefExtractor.extract("stripe", node));
    }

    @Test
    void invalidJsonProducesNonJsonPayload() {
        var sample = SamplePayloadBuilder.build("stripe", "invalid_json");
        assertThrows(Exception.class, () -> mapper.readTree(sample.payloadRaw()));
        assertEquals("unknown", EventMetadataExtractor.extractEventType(null, sample.eventTypeHeader()));
    }

    @Test
    void generatesUniqueIdsEachCall() {
        var first = SamplePayloadBuilder.build("stripe", "payment_succeeded");
        var second = SamplePayloadBuilder.build("stripe", "payment_succeeded");
        assertNotEquals(first.idempotencyKey(), second.idempotencyKey());
    }

    @Test
    void rejectsUnknownPreset() {
        assertThrows(IllegalArgumentException.class, () -> SamplePayloadBuilder.build("stripe", "nope"));
    }
}
