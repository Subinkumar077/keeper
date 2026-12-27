package com.keeper.ingest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

class SummaryRefExtractorTest {

    private final ObjectMapper mapper = new ObjectMapper();

    private JsonNode parse(String json) throws Exception {
        return mapper.readTree(json);
    }

    @Test
    void stripePrefersObjectId() throws Exception {
        JsonNode payload = parse("""
                {
                  "id": "evt_123",
                  "type": "payment_intent.succeeded",
                  "data": {
                    "object": {
                      "id": "pi_999",
                      "receipt_email": "buyer@example.com"
                    }
                  }
                }
                """);
        assertEquals("pi_999", SummaryRefExtractor.extract("stripe", payload));
    }

    @Test
    void stripeFallsBackToReceiptEmail() throws Exception {
        JsonNode payload = parse("""
                {
                  "type": "charge.succeeded",
                  "data": {
                    "object": {
                      "receipt_email": "buyer@example.com"
                    }
                  }
                }
                """);
        assertEquals("buyer@example.com", SummaryRefExtractor.extract("stripe", payload));
    }

    @Test
    void shopifyPrefersOrderNumber() throws Exception {
        JsonNode payload = parse("""
                {
                  "order_number": 1042,
                  "email": "customer@example.com"
                }
                """);
        assertEquals("1042", SummaryRefExtractor.extract("shopify", payload));
    }

    @Test
    void shopifyFallsBackToEmail() throws Exception {
        JsonNode payload = parse("""
                {
                  "email": "customer@example.com"
                }
                """);
        assertEquals("customer@example.com", SummaryRefExtractor.extract("shopify", payload));
    }

    @Test
    void githubCombinesRepoAndShortSha() throws Exception {
        JsonNode payload = parse("""
                {
                  "repository": {
                    "full_name": "acme/store-api"
                  },
                  "after": "abcdef1234567890"
                }
                """);
        assertEquals("acme/store-api@abcdef1", SummaryRefExtractor.extract("github", payload));
    }

    @Test
    void githubHandlesMissingSha() throws Exception {
        JsonNode payload = parse("""
                {
                  "repository": {
                    "full_name": "acme/store-api"
                  }
                }
                """);
        assertEquals("acme/store-api", SummaryRefExtractor.extract("github", payload));
    }

    @Test
    void unknownSourceOrShapeReturnsNull() throws Exception {
        JsonNode payload = parse("""
                {"foo": "bar"}
                """);
        assertNull(SummaryRefExtractor.extract("custom", payload));
        assertNull(SummaryRefExtractor.extract("stripe", payload));
        assertNull(SummaryRefExtractor.extract("shopify", payload));
        assertNull(SummaryRefExtractor.extract("github", payload));
    }

    @Test
    void nullOrInvalidJsonNeverThrows() {
        assertNull(SummaryRefExtractor.extract("stripe", null));
        assertNull(SummaryRefExtractor.extract(null, null));
    }
}
