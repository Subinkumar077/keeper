package com.keeper.worker;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.OptionalLong;
import org.junit.jupiter.api.Test;

class RetryPolicyTest {

    @Test
    void backoffGrowsExponentiallyAndCapsAtMax() {
        assertEquals(5.0, RetryPolicy.computeDelaySeconds(1, 5, 120, 0.2, null, 0.0), 0.001);
        assertEquals(10.0, RetryPolicy.computeDelaySeconds(2, 5, 120, 0.2, null, 0.0), 0.001);
        assertEquals(20.0, RetryPolicy.computeDelaySeconds(3, 5, 120, 0.2, null, 0.0), 0.001);
        assertEquals(40.0, RetryPolicy.computeDelaySeconds(4, 5, 120, 0.2, null, 0.0), 0.001);
        assertEquals(80.0, RetryPolicy.computeDelaySeconds(5, 5, 120, 0.2, null, 0.0), 0.001);
        assertEquals(120.0, RetryPolicy.computeDelaySeconds(6, 5, 120, 0.2, null, 0.0), 0.001);
    }

    @Test
    void jitterScalesUpToMaxPercent() {
        assertEquals(10.0, RetryPolicy.computeDelaySeconds(2, 5, 120, 0.2, null, 0.0), 0.001);
        assertEquals(11.0, RetryPolicy.computeDelaySeconds(2, 5, 120, 0.2, null, 0.5), 0.001);
        assertEquals(12.0, RetryPolicy.computeDelaySeconds(2, 5, 120, 0.2, null, 1.0), 0.001);
    }

    @Test
    void retryAfterOverridesBaseDelayAndStillAppliesJitter() {
        assertEquals(30.0, RetryPolicy.computeDelaySeconds(1, 5, 120, 0.2, 30L, 0.0), 0.001);
        assertEquals(36.0, RetryPolicy.computeDelaySeconds(1, 5, 120, 0.2, 30L, 1.0), 0.001);
    }

    @Test
    void parseRetryAfterHandlesValidAndInvalidValues() {
        assertEquals(OptionalLong.of(0), RetryPolicy.parseRetryAfterSeconds("0"));
        assertEquals(OptionalLong.of(42), RetryPolicy.parseRetryAfterSeconds(" 42 "));
        assertEquals(OptionalLong.of(3600), RetryPolicy.parseRetryAfterSeconds("3600"));
        assertTrue(RetryPolicy.parseRetryAfterSeconds("3601").isEmpty());
        assertTrue(RetryPolicy.parseRetryAfterSeconds("-5").isEmpty());
        assertTrue(RetryPolicy.parseRetryAfterSeconds("Wed, 21 Oct 2026 07:28:00 GMT").isEmpty());
        assertTrue(RetryPolicy.parseRetryAfterSeconds("").isEmpty());
        assertTrue(RetryPolicy.parseRetryAfterSeconds(null).isEmpty());
    }
}
