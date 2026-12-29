export type ApiError = { error?: string };

export interface SummaryResponse {
  windowHours: number;
  eventsReceived: number;
  deliveriesSucceeded: number;
  deliveriesFailedUnrecovered: number;
  deliveriesRetrying: number;
  deliveriesInFlight: number;
  lastEventAt: string | null;
  needsAttention: NeedsAttentionItem[];
}

export interface NeedsAttentionItem {
  destinationId: string;
  destinationSlug: string;
  destinationName: string;
  failedCount: number;
  retryingCount: number;
  lastFailureAt: string | null;
  isPaused: boolean;
}

export interface DeliveryCounts {
  succeeded: number;
  failedUnrecovered: number;
  recovered: number;
  retrying: number;
  pending: number;
  inFlight: number;
}

export interface DestinationChip {
  destinationSlug: string;
  destinationName: string;
  status: string;
  recovered: boolean;
}

export interface EventListItem {
  id: string;
  sourceSlug: string;
  sourceName: string;
  eventType: string;
  summaryRef: string | null;
  externalEventId: string | null;
  receivedAt: string;
  payloadBytes: number;
  status: string;
  deliveryCounts: DeliveryCounts;
  chips: DestinationChip[];
}

export interface EventsPageResponse {
  items: EventListItem[];
  nextCursor: string | null;
}

export interface EventDetail {
  id: string;
  sourceSlug: string;
  sourceName: string;
  eventType: string;
  summaryRef: string | null;
  externalEventId: string | null;
  receivedAt: string;
  headers: Record<string, unknown>;
  payloadRaw: string;
  payloadJson: unknown;
  payloadBytes: number;
}

export interface AttemptDetail {
  attemptNumber: number;
  startedAt: string;
  finishedAt: string;
  durationMs: number;
  httpStatus: number | null;
  outcome: string;
  responseSnippet: string | null;
  errorMessage: string | null;
}

export interface DeliveryDetail {
  id: string;
  destinationId: string;
  destinationSlug: string;
  destinationName: string;
  destinationKind: string;
  simMode: string | null;
  simDelayMs: number | null;
  status: string;
  attemptCount: number;
  maxAttempts: number;
  nextAttemptAt: string | null;
  createdAt: string;
  completedAt: string | null;
  lastHttpStatus: number | null;
  lastError: string | null;
  lastDurationMs: number | null;
  lastAttemptedAt: string | null;
  replayedFromDeliveryId: string | null;
  recovered: boolean;
  recoveredByDeliveryId: string | null;
  replayChildIds: string[];
  attempts: AttemptDetail[];
}

export interface EventDetailResponse {
  event: EventDetail;
  deliveries: DeliveryDetail[];
}

export interface DestinationView {
  id: string;
  slug: string;
  name: string;
  kind: string;
  targetUrl: string;
  maxAttempts: number;
  timeoutMs: number;
  maxInFlight: number;
  isPaused: boolean;
  simMode: string;
  simStatusCode: number;
  simDelayMs: number;
  createdAt: string;
  updatedAt: string;
  counts: {
    pending: number;
    inFlight: number;
    retrying: number;
    failedUnrecovered: number;
    succeededWindow: number;
  };
}

export interface SourceSubscription {
  destinationSlug: string;
  destinationName: string;
  eventTypeFilter: string | null;
  isActive: boolean;
}

export interface SourceView {
  id: string;
  slug: string;
  name: string;
  isActive: boolean;
  ingestToken: string;
  subscriptions: SourceSubscription[];
}

export interface OutageDestination {
  id: string;
  slug: string;
  name: string;
  isPaused: boolean;
  simMode: string;
}

export interface OutageBucket {
  bucketStart: string;
  failed: number;
  recovered: number;
}

export interface OutageItem {
  deliveryId: string;
  eventId: string;
  summaryRef: string | null;
  eventType: string;
  externalEventId: string | null;
  receivedAt: string;
  status: string;
  attemptCount: number;
  maxAttempts: number;
  lastHttpStatus: number | null;
  lastError: string | null;
  firstAttemptAt: string | null;
  lastAttemptAt: string | null;
  recovered: boolean;
  recoveredAt: string | null;
}

export interface OutageResponse {
  destination: OutageDestination;
  from: string;
  to: string;
  affectedCount: number;
  recoveredCount: number;
  stillFailingNow: number;
  buckets: OutageBucket[];
  items: OutageItem[];
}

export interface ReplayResponse {
  created: number;
  skipped: number;
  newDeliveryIds: string[];
}

export interface OutageReplayResponse {
  created: number;
  skipped: number;
}
