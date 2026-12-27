package com.keeper.worker;

import java.util.UUID;

public record ClaimedDelivery(
        UUID id,
        UUID eventId,
        UUID destinationId,
        int attemptCount,
        int maxAttempts,
        UUID leaseToken,
        String sourceSlug,
        String eventType,
        String payloadRaw,
        String headersJson,
        String destinationSlug,
        String targetUrl,
        String kind,
        String signingSecret,
        int timeoutMs,
        String simMode,
        int simStatusCode,
        int simDelayMs
) {
}
