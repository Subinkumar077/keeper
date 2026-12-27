package com.keeper.api;

import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Set;
import java.util.UUID;

public final class QueryValidation {

    public static final Set<String> VALID_EVENT_STATUSES = Set.of(
            "all", "needs_attention", "recovering", "delivered", "no_destinations"
    );

    public static final Set<String> VALID_SIM_MODES = Set.of("healthy", "fail", "slow");
    public static final Duration MAX_OUTAGE_RANGE = Duration.ofDays(30);

    private QueryValidation() {
    }

    public record EventCursor(Instant receivedAt, UUID id) {
    }

    public static String encodeCursor(Instant receivedAt, UUID id) {
        return receivedAt.toString() + "|" + id.toString();
    }

    public static EventCursor decodeCursor(String cursor) {
        if (cursor == null || cursor.isBlank()) {
            return null;
        }
        String[] parts = cursor.trim().split("\\|");
        if (parts.length != 2) {
            throw ApiException.badRequest("Invalid cursor format");
        }
        try {
            Instant ts = Instant.parse(parts[0]);
            UUID id = UUID.fromString(parts[1]);
            return new EventCursor(ts, id);
        } catch (IllegalArgumentException | DateTimeParseException e) {
            throw ApiException.badRequest("Invalid cursor format");
        }
    }

    public static String validateEventStatus(String status) {
        if (status == null || status.isBlank()) {
            return "all";
        }
        String normalized = status.trim().toLowerCase();
        if (!VALID_EVENT_STATUSES.contains(normalized)) {
            throw ApiException.badRequest(
                    "Invalid status. Expected one of: all, needs_attention, recovering, delivered, no_destinations"
            );
        }
        return normalized;
    }

    public static Instant parseIsoInstant(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Instant.parse(value.trim());
        } catch (DateTimeParseException e) {
            throw ApiException.badRequest("Invalid ISO-8601 UTC timestamp for " + fieldName);
        }
    }

    public static void validateOutageWindow(Instant from, Instant to) {
        if (from == null || to == null) {
            throw ApiException.badRequest("Both from and to timestamps are required");
        }
        if (!from.isBefore(to)) {
            throw ApiException.badRequest("from must be before to");
        }
        if (Duration.between(from, to).compareTo(MAX_OUTAGE_RANGE) > 0) {
            throw ApiException.badRequest("Outage window cannot exceed 30 days");
        }
    }

    public static void validateDestinationPatch(
            ApiDtos.DestinationPatchRequest req,
            String kind,
            boolean allowRealTargets
    ) {
        if (req == null) {
            throw ApiException.badRequest("Request body is required");
        }
        if (req.simMode() != null && !VALID_SIM_MODES.contains(req.simMode().trim().toLowerCase())) {
            throw ApiException.badRequest("simMode must be one of: healthy, fail, slow");
        }
        if (req.simStatusCode() != null && (req.simStatusCode() < 100 || req.simStatusCode() > 599)) {
            throw ApiException.badRequest("simStatusCode must be between 100 and 599");
        }
        if (req.simDelayMs() != null && (req.simDelayMs() < 0 || req.simDelayMs() > 60000)) {
            throw ApiException.badRequest("simDelayMs must be between 0 and 60000");
        }
        if (req.maxAttempts() != null && (req.maxAttempts() < 1 || req.maxAttempts() > 10)) {
            throw ApiException.badRequest("maxAttempts must be between 1 and 10");
        }
        if (req.timeoutMs() != null && (req.timeoutMs() < 100 || req.timeoutMs() > 30000)) {
            throw ApiException.badRequest("timeoutMs must be between 100 and 30000");
        }
        if (req.maxInFlight() != null && (req.maxInFlight() < 1 || req.maxInFlight() > 10)) {
            throw ApiException.badRequest("maxInFlight must be between 1 and 10");
        }
        if (req.targetUrl() != null && "http".equalsIgnoreCase(kind)) {
            if (!allowRealTargets) {
                throw ApiException.badRequest("Real targets are disabled on this instance");
            }
            String url = req.targetUrl().trim();
            if (!url.startsWith("https://")) {
                throw ApiException.badRequest("targetUrl must use https:// when kind is http");
            }
        }
    }
}
