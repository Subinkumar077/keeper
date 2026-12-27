package com.keeper.worker;

import java.util.OptionalLong;

public final class DeliveryResultClassifier {

    public static final int MAX_SNIPPET_LENGTH = 2048;

    private DeliveryResultClassifier() {
    }

    public record Classification(
            String outcome,
            boolean succeeded,
            boolean retryable,
            Long retryAfterSeconds,
            String errorMessage
    ) {
    }

    public static Classification classifyHttpStatus(int statusCode, String body, String retryAfterHeader) {
        if (statusCode >= 200 && statusCode <= 299) {
            return new Classification(AttemptOutcome.SUCCEEDED, true, false, null, null);
        }
        if (statusCode == 408) {
            return new Classification(
                    AttemptOutcome.FAILED,
                    false,
                    true,
                    null,
                    formatHttpError(statusCode, body)
            );
        }
        if (statusCode == 429) {
            OptionalLong retryAfter = RetryPolicy.parseRetryAfterSeconds(retryAfterHeader);
            return new Classification(
                    AttemptOutcome.FAILED,
                    false,
                    true,
                    retryAfter.isPresent() ? retryAfter.getAsLong() : null,
                    formatHttpError(statusCode, body)
            );
        }
        if (statusCode >= 400 && statusCode <= 499) {
            return new Classification(
                    AttemptOutcome.FAILED,
                    false,
                    false,
                    null,
                    formatHttpError(statusCode, body)
            );
        }
        // 5xx and any other unexpected non-2xx status are retryable
        return new Classification(
                AttemptOutcome.FAILED,
                false,
                true,
                null,
                formatHttpError(statusCode, body)
        );
    }

    public static Classification classifyTimeout(String errorMessage) {
        return new Classification(AttemptOutcome.TIMEOUT, false, true, null, errorMessage);
    }

    public static Classification classifyIoError(String errorMessage) {
        return new Classification(AttemptOutcome.FAILED, false, true, null, errorMessage);
    }

    public static Classification classifyPermanentError(String errorMessage) {
        return new Classification(AttemptOutcome.FAILED, false, false, null, errorMessage);
    }

    public static String truncateSnippet(String body) {
        if (body == null) {
            return null;
        }
        if (body.length() <= MAX_SNIPPET_LENGTH) {
            return body;
        }
        int end = MAX_SNIPPET_LENGTH;
        if (Character.isHighSurrogate(body.charAt(end - 1))) {
            end--;
        }
        return body.substring(0, end);
    }

    private static String formatHttpError(int statusCode, String body) {
        String prefix = "HTTP " + statusCode;
        if (body == null || body.isBlank()) {
            return prefix;
        }
        String singleLine = body.replace('\r', ' ').replace('\n', ' ').trim();
        if (singleLine.length() > 160) {
            singleLine = singleLine.substring(0, 160);
        }
        return prefix + ": " + singleLine;
    }
}
