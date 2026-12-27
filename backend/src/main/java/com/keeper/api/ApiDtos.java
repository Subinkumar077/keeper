package com.keeper.api;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class ApiDtos {

    private ApiDtos() {
    }

    public record SummaryResponse(
            int windowHours,
            long eventsReceived,
            long deliveriesSucceeded,
            long deliveriesFailedUnrecovered,
            long deliveriesRetrying,
            long deliveriesInFlight,
            String lastEventAt,
            List<NeedsAttentionItem> needsAttention
    ) {
    }

    public record NeedsAttentionItem(
            UUID destinationId,
            String destinationSlug,
            String destinationName,
            long failedCount,
            long retryingCount,
            String lastFailureAt,
            boolean isPaused
    ) {
    }

    public record EventsPageResponse(
            List<EventListItem> items,
            String nextCursor
    ) {
    }

    public record EventListItem(
            UUID id,
            String sourceSlug,
            String sourceName,
            String eventType,
            String summaryRef,
            String externalEventId,
            String receivedAt,
            int payloadBytes,
            String status,
            DeliveryCounts deliveryCounts,
            List<DestinationChip> chips
    ) {
    }

    public record DeliveryCounts(
            int succeeded,
            int failedUnrecovered,
            int recovered,
            int retrying,
            int pending,
            int inFlight
    ) {
    }

    public record DestinationChip(
            String destinationSlug,
            String destinationName,
            String status,
            boolean recovered
    ) {
    }

    public record EventDetailResponse(
            EventDetail event,
            List<DeliveryDetail> deliveries
    ) {
    }

    public record EventDetail(
            UUID id,
            String sourceSlug,
            String sourceName,
            String eventType,
            String summaryRef,
            String externalEventId,
            String receivedAt,
            Map<String, Object> headers,
            String payloadRaw,
            JsonNode payloadJson,
            int payloadBytes
    ) {
    }

    public record DeliveryDetail(
            UUID id,
            UUID destinationId,
            String destinationSlug,
            String destinationName,
            String destinationKind,
            String simMode,
            Integer simDelayMs,
            String status,
            int attemptCount,
            int maxAttempts,
            String nextAttemptAt,
            String createdAt,
            String completedAt,
            Integer lastHttpStatus,
            String lastError,
            Integer lastDurationMs,
            String lastAttemptedAt,
            UUID replayedFromDeliveryId,
            boolean recovered,
            UUID recoveredByDeliveryId,
            List<UUID> replayChildIds,
            List<AttemptDetail> attempts
    ) {
    }

    public record AttemptDetail(
            int attemptNumber,
            String startedAt,
            String finishedAt,
            int durationMs,
            Integer httpStatus,
            String outcome,
            String responseSnippet,
            String errorMessage
    ) {
    }

    public record ReplayRequest(
            List<UUID> deliveryIds,
            List<String> destinationSlugs
    ) {
    }

    public record ReplayResponse(
            int created,
            int skipped,
            List<UUID> newDeliveryIds
    ) {
    }

    public record OutageResponse(
            OutageDestination destination,
            String from,
            String to,
            int affectedCount,
            int recoveredCount,
            long stillFailingNow,
            List<OutageBucket> buckets,
            List<OutageItem> items
    ) {
    }

    public record OutageDestination(
            UUID id,
            String slug,
            String name,
            boolean isPaused,
            String simMode
    ) {
    }

    public record OutageBucket(
            String bucketStart,
            long failed,
            long recovered
    ) {
    }

    public record OutageItem(
            UUID deliveryId,
            UUID eventId,
            String summaryRef,
            String eventType,
            String externalEventId,
            String receivedAt,
            String status,
            int attemptCount,
            int maxAttempts,
            Integer lastHttpStatus,
            String lastError,
            String firstAttemptAt,
            String lastAttemptAt,
            boolean recovered,
            String recoveredAt
    ) {
    }

    public record OutageReplayRequest(
            String destinationSlug,
            String from,
            String to,
            Boolean includeRecovered
    ) {
    }

    public record OutageReplayResponse(
            int created,
            int skipped
    ) {
    }

    public record DestinationView(
            UUID id,
            String slug,
            String name,
            String kind,
            String targetUrl,
            int maxAttempts,
            int timeoutMs,
            int maxInFlight,
            boolean isPaused,
            String simMode,
            int simStatusCode,
            int simDelayMs,
            String createdAt,
            String updatedAt,
            DestinationCounts counts
    ) {
    }

    public record DestinationCounts(
            long pending,
            long inFlight,
            long retrying,
            long failedUnrecovered,
            long succeededWindow
    ) {
    }

    public record DestinationPatchRequest(
            String name,
            Boolean isPaused,
            String simMode,
            Integer simStatusCode,
            Integer simDelayMs,
            Integer maxAttempts,
            Integer timeoutMs,
            Integer maxInFlight,
            String targetUrl
    ) {
    }

    public record SourceView(
            UUID id,
            String slug,
            String name,
            boolean isActive,
            String ingestToken,
            List<SourceSubscription> subscriptions
    ) {
    }

    public record SourceSubscription(
            String destinationSlug,
            String destinationName,
            String eventTypeFilter,
            boolean isActive
    ) {
    }
}
