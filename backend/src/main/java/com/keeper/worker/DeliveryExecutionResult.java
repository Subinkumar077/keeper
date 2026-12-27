package com.keeper.worker;

import java.time.Instant;

public record DeliveryExecutionResult(
        Instant startedAt,
        Instant finishedAt,
        int durationMs,
        Integer httpStatus,
        String responseSnippet,
        DeliveryResultClassifier.Classification classification
) {
}
