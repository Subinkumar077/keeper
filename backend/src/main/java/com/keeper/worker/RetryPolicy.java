package com.keeper.worker;

import java.util.OptionalLong;
import java.util.concurrent.ThreadLocalRandom;

public final class RetryPolicy {

    private static final long MAX_RETRY_AFTER_SECONDS = 3600L;

    private RetryPolicy() {
    }

    public static OptionalLong parseRetryAfterSeconds(String headerValue) {
        if (headerValue == null) {
            return OptionalLong.empty();
        }
        String trimmed = headerValue.trim();
        if (trimmed.isEmpty()) {
            return OptionalLong.empty();
        }
        try {
            long seconds = Long.parseLong(trimmed);
            if (seconds < 0 || seconds > MAX_RETRY_AFTER_SECONDS) {
                return OptionalLong.empty();
            }
            return OptionalLong.of(seconds);
        } catch (NumberFormatException ignored) {
            return OptionalLong.empty();
        }
    }

    public static double computeDelaySeconds(
            int attemptCount,
            long baseSeconds,
            long maxSeconds,
            double jitter,
            Long retryAfterSeconds
    ) {
        return computeDelaySeconds(
                attemptCount,
                baseSeconds,
                maxSeconds,
                jitter,
                retryAfterSeconds,
                ThreadLocalRandom.current().nextDouble()
        );
    }

    public static double computeDelaySeconds(
            int attemptCount,
            long baseSeconds,
            long maxSeconds,
            double jitter,
            Long retryAfterSeconds,
            double randomUnit
    ) {
        double rawDelay;
        if (retryAfterSeconds != null) {
            rawDelay = retryAfterSeconds;
        } else {
            int exponent = Math.max(0, attemptCount - 1);
            double computed = baseSeconds * Math.pow(2.0, exponent);
            rawDelay = Math.min(computed, maxSeconds);
        }
        double clampedJitter = Math.max(0.0, jitter);
        double clampedRandom = Math.max(0.0, Math.min(1.0, randomUnit));
        return rawDelay * (1.0 + clampedRandom * clampedJitter);
    }
}
