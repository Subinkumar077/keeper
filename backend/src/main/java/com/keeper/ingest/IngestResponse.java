package com.keeper.ingest;

import java.util.List;
import java.util.UUID;

public record IngestResponse(
        UUID eventId,
        boolean duplicate,
        List<DeliverySummary> deliveries
) {
    public record DeliverySummary(
            UUID id,
            String destinationSlug,
            String destinationName,
            String status
    ) {
    }
}
