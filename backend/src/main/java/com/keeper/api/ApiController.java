package com.keeper.api;

import com.keeper.worker.WorkerProperties;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class ApiController {

    private final SummaryRepository summaryRepository;
    private final EventQueryRepository eventQueryRepository;
    private final OutageRepository outageRepository;
    private final CatalogRepository catalogRepository;
    private final WorkerProperties workerProperties;

    public ApiController(
            SummaryRepository summaryRepository,
            EventQueryRepository eventQueryRepository,
            OutageRepository outageRepository,
            CatalogRepository catalogRepository,
            WorkerProperties workerProperties
    ) {
        this.summaryRepository = summaryRepository;
        this.eventQueryRepository = eventQueryRepository;
        this.outageRepository = outageRepository;
        this.catalogRepository = catalogRepository;
        this.workerProperties = workerProperties;
    }

    @GetMapping("/summary")
    public ApiDtos.SummaryResponse summary(@RequestParam(defaultValue = "24") int hours) {
        if (hours < 1 || hours > 720) {
            throw ApiException.badRequest("hours must be between 1 and 720");
        }
        return summaryRepository.getSummary(hours);
    }

    @GetMapping("/events")
    public ApiDtos.EventsPageResponse events(
            @RequestParam(defaultValue = "all") String status,
            @RequestParam(required = false) String sourceSlug,
            @RequestParam(required = false) String destinationSlug,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(defaultValue = "50") int limit,
            @RequestParam(required = false) String cursor
    ) {
        String validStatus = QueryValidation.validateEventStatus(status);
        if (limit < 1 || limit > 200) {
            throw ApiException.badRequest("limit must be between 1 and 200");
        }
        Instant fromInstant = QueryValidation.parseIsoInstant(from, "from");
        Instant toInstant = QueryValidation.parseIsoInstant(to, "to");
        if (fromInstant != null && toInstant != null && !fromInstant.isBefore(toInstant)) {
            throw ApiException.badRequest("from must be before to");
        }
        QueryValidation.EventCursor parsedCursor = QueryValidation.decodeCursor(cursor);
        return eventQueryRepository.listEvents(
                validStatus, sourceSlug, destinationSlug, q, fromInstant, toInstant, limit, parsedCursor
        );
    }

    @GetMapping("/events/{id}")
    public ApiDtos.EventDetailResponse eventDetail(@PathVariable UUID id) {
        return eventQueryRepository.getEventDetail(id);
    }

    @PostMapping("/events/{id}/replay")
    public ApiDtos.ReplayResponse replayEvent(
            @PathVariable UUID id,
            @RequestBody(required = false) ApiDtos.ReplayRequest request
    ) {
        return eventQueryRepository.replayEvent(id, request);
    }

    @GetMapping("/outages")
    public ApiDtos.OutageResponse outages(
            @RequestParam String destinationSlug,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(defaultValue = "false") boolean includeRecovered
    ) {
        Instant toInstant = to != null && !to.isBlank()
                ? QueryValidation.parseIsoInstant(to, "to")
                : Instant.now();
        Instant fromInstant = from != null && !from.isBlank()
                ? QueryValidation.parseIsoInstant(from, "from")
                : toInstant.minus(24, ChronoUnit.HOURS);
        QueryValidation.validateOutageWindow(fromInstant, toInstant);
        return outageRepository.getOutage(destinationSlug, fromInstant, toInstant, includeRecovered);
    }

    @PostMapping("/outages/replay")
    public ApiDtos.OutageReplayResponse replayOutage(@RequestBody ApiDtos.OutageReplayRequest request) {
        if (request == null || request.destinationSlug() == null || request.destinationSlug().isBlank()) {
            throw ApiException.badRequest("destinationSlug is required");
        }
        Instant toInstant = request.to() != null && !request.to().isBlank()
                ? QueryValidation.parseIsoInstant(request.to(), "to")
                : Instant.now();
        Instant fromInstant = request.from() != null && !request.from().isBlank()
                ? QueryValidation.parseIsoInstant(request.from(), "from")
                : toInstant.minus(24, ChronoUnit.HOURS);
        QueryValidation.validateOutageWindow(fromInstant, toInstant);
        return outageRepository.replayOutage(request.destinationSlug(), fromInstant, toInstant);
    }

    @GetMapping("/destinations")
    public List<ApiDtos.DestinationView> destinations() {
        return catalogRepository.listDestinations();
    }

    @PatchMapping("/destinations/{id}")
    public ApiDtos.DestinationView patchDestination(
            @PathVariable UUID id,
            @RequestBody ApiDtos.DestinationPatchRequest request
    ) {
        return catalogRepository.patchDestination(id, request, workerProperties.isAllowRealTargets());
    }

    @GetMapping("/sources")
    public List<ApiDtos.SourceView> sources() {
        return catalogRepository.listSources();
    }
}
