package com.keeper.worker;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class DeliveryResultClassifierTest {

    @Test
    void classifies2xxAsSucceeded() {
        var r200 = DeliveryResultClassifier.classifyHttpStatus(200, "ok", null);
        assertEquals(AttemptOutcome.SUCCEEDED, r200.outcome());
        assertTrue(r200.succeeded());
        assertFalse(r200.retryable());

        var r204 = DeliveryResultClassifier.classifyHttpStatus(204, "", null);
        assertEquals(AttemptOutcome.SUCCEEDED, r204.outcome());
        assertTrue(r204.succeeded());
        assertFalse(r204.retryable());
    }

    @Test
    void classifiesPermanent4xxWithoutRetry() {
        var r400 = DeliveryResultClassifier.classifyHttpStatus(400, "bad payload", null);
        assertEquals(AttemptOutcome.FAILED, r400.outcome());
        assertFalse(r400.succeeded());
        assertFalse(r400.retryable());
        assertEquals("HTTP 400: bad payload", r400.errorMessage());

        var r404 = DeliveryResultClassifier.classifyHttpStatus(404, "not found", null);
        assertEquals(AttemptOutcome.FAILED, r404.outcome());
        assertFalse(r404.succeeded());
        assertFalse(r404.retryable());
        assertEquals("HTTP 404: not found", r404.errorMessage());
    }

    @Test
    void classifies408AsRetryableFailure() {
        var r408 = DeliveryResultClassifier.classifyHttpStatus(408, "request timeout", null);
        assertEquals(AttemptOutcome.FAILED, r408.outcome());
        assertFalse(r408.succeeded());
        assertTrue(r408.retryable());
        assertNull(r408.retryAfterSeconds());
    }

    @Test
    void classifies429WithAndWithoutRetryAfter() {
        var withHeader = DeliveryResultClassifier.classifyHttpStatus(429, "slow down", "25");
        assertEquals(AttemptOutcome.FAILED, withHeader.outcome());
        assertTrue(withHeader.retryable());
        assertEquals(25L, withHeader.retryAfterSeconds());

        var withoutHeader = DeliveryResultClassifier.classifyHttpStatus(429, "slow down", null);
        assertEquals(AttemptOutcome.FAILED, withoutHeader.outcome());
        assertTrue(withoutHeader.retryable());
        assertNull(withoutHeader.retryAfterSeconds());

        var tooLargeHeader = DeliveryResultClassifier.classifyHttpStatus(429, "slow down", "9999");
        assertTrue(tooLargeHeader.retryable());
        assertNull(tooLargeHeader.retryAfterSeconds());
    }

    @Test
    void classifies5xxAsRetryableFailure() {
        var r500 = DeliveryResultClassifier.classifyHttpStatus(500, "server error", null);
        assertEquals(AttemptOutcome.FAILED, r500.outcome());
        assertFalse(r500.succeeded());
        assertTrue(r500.retryable());
    }

    @Test
    void classifiesTimeoutAndIoError() {
        var timeout = DeliveryResultClassifier.classifyTimeout("Simulated timeout after 5000ms");
        assertEquals(AttemptOutcome.TIMEOUT, timeout.outcome());
        assertTrue(timeout.retryable());

        var io = DeliveryResultClassifier.classifyIoError("ConnectException: refused");
        assertEquals(AttemptOutcome.FAILED, io.outcome());
        assertTrue(io.retryable());
    }

    @Test
    void truncatesSnippetSafely() {
        String longText = "a".repeat(3000);
        assertEquals(DeliveryResultClassifier.MAX_SNIPPET_LENGTH,
                DeliveryResultClassifier.truncateSnippet(longText).length());
        assertNull(DeliveryResultClassifier.truncateSnippet(null));
    }
}
