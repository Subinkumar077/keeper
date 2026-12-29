import { useCallback, useEffect, useMemo, useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import PageHeader from '../components/PageHeader';
import StatusMessage from '../components/StatusMessage';
import { fetchJson } from '../lib/api';
import { usePolling } from '../hooks/usePolling';
import { relativeTime, statusLabel } from '../lib/format';
import type { EventListItem, EventsPageResponse, SourceView, SummaryResponse } from '../types/api';

const STATUSES = ['all', 'needs_attention', 'recovering', 'delivered', 'no_destinations'] as const;

export default function EventsPage() {
  const [searchParams, setSearchParams] = useSearchParams();
  const status = searchParams.get('status') ?? 'all';
  const source = searchParams.get('source') ?? '';
  const q = searchParams.get('q') ?? '';

  const [summary, setSummary] = useState<SummaryResponse | null>(null);
  const [summaryError, setSummaryError] = useState<string | null>(null);
  const [events, setEvents] = useState<EventListItem[]>([]);
  const [nextCursor, setNextCursor] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);
  const [loadingMore, setLoadingMore] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [sources, setSources] = useState<SourceView[]>([]);

  const queryString = useMemo(() => {
    const params = new URLSearchParams();
    params.set('status', status);
    if (source) params.set('sourceSlug', source);
    if (q.trim()) params.set('q', q.trim());
    params.set('limit', '50');
    return params.toString();
  }, [status, source, q]);

  const loadSummary = useCallback(async () => {
    try {
      const data = await fetchJson<SummaryResponse>('/api/summary');
      setSummary(data);
      setSummaryError(null);
    } catch (err) {
      setSummaryError(err instanceof Error ? err.message : 'Failed to load summary.');
    }
  }, []);

  const loadEvents = useCallback(async (
    append = false,
    cursor?: string | null,
    backgroundRefresh = false,
  ) => {
    if (append) {
      setLoadingMore(true);
    } else if (!backgroundRefresh) {
      setLoading(true);
      setError(null);
    }
    try {
      const params = new URLSearchParams(queryString);
      if (cursor) params.set('cursor', cursor);
      const data = await fetchJson<EventsPageResponse>(`/api/events?${params.toString()}`);
      setEvents((prev) => {
        const pageIds = new Set(data.items.map((event) => event.id));
        if (append) {
          const existingIds = new Set(prev.map((event) => event.id));
          return [...prev, ...data.items.filter((event) => !existingIds.has(event.id))];
        }
        if (backgroundRefresh && status === 'all') {
          return [...data.items, ...prev.filter((event) => !pageIds.has(event.id))];
        }
        return data.items;
      });
      setNextCursor(data.nextCursor);
      setError(null);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to load events.');
    } finally {
      if (append) setLoadingMore(false);
      else if (!backgroundRefresh) setLoading(false);
    }
  }, [queryString, status]);

  useEffect(() => {
    fetchJson<SourceView[]>('/api/sources')
      .then(setSources)
      .catch(() => setSources([]));
  }, []);

  useEffect(() => {
    loadEvents(false);
  }, [loadEvents]);

  useEffect(() => {
    loadSummary();
  }, [loadSummary]);

  usePolling(async () => {
    await Promise.all([
      loadSummary(),
      loadEvents(false, null, true),
    ]);
  }, 5000, true);

  const updateParam = (key: string, value: string) => {
    const next = new URLSearchParams(searchParams);
    if (value && value !== 'all') next.set(key, value);
    else next.delete(key);
    setSearchParams(next);
  };

  return (
    <>
      <PageHeader
        title="Events"
        description="Every webhook accepted by Keeper, newest first."
      />

      {summaryError ? (
        <p className="status-message status-error">{summaryError}</p>
      ) : summary ? (
        <section className="summary-strip" aria-label="Summary">
          {summary.deliveriesFailedUnrecovered > 0 && summary.needsAttention[0] ? (
            <Link
              className="needs-you-link"
              to={`/outages?destination=${encodeURIComponent(summary.needsAttention[0].destinationSlug)}`}
            >
              <strong>{summary.deliveriesFailedUnrecovered}</strong> need you
            </Link>
          ) : (
            <span>
              <strong>{summary.deliveriesFailedUnrecovered}</strong> need you
            </span>
          )}
          <span>
            <strong>{summary.deliveriesRetrying}</strong> recovering
          </span>
          <span>
            <strong>{summary.eventsReceived}</strong> received in {summary.windowHours}h
          </span>
          <span>
            Last event {summary.lastEventAt ? relativeTime(summary.lastEventAt) : 'never'}
          </span>
        </section>
      ) : (
        <p className="status-message status-loading">Loading summary...</p>
      )}

      {summary && summary.needsAttention.length > 0 && (
        <section className="needs-attention" aria-label="Needs attention">
          <h2>Needs you</h2>
          <ul>
            {summary.needsAttention.map((item) => (
              <li key={item.destinationId}>
                <Link
                  className="attention-destination-link"
                  to={`/outages?destination=${encodeURIComponent(item.destinationSlug)}`}
                >
                  <strong>{item.destinationName}</strong> failed {item.failedCount} time
                  {item.failedCount === 1 ? '' : 's'}
                  {item.retryingCount > 0 ? `, ${item.retryingCount} retrying` : ''}
                  {item.lastFailureAt ? ` (last ${relativeTime(item.lastFailureAt)})` : ''}
                </Link>
              </li>
            ))}
          </ul>
        </section>
      )}

      <div className="filter-row">
        <div className="filter-group" role="group" aria-label="Status filter">
          {STATUSES.map((value) => (
            <button
              key={value}
              type="button"
              className={value === status ? 'filter-active' : ''}
              onClick={() => updateParam('status', value)}
            >
              {value === 'all' ? 'All' : statusLabel(value)}
            </button>
          ))}
        </div>
        <select
          aria-label="Source filter"
          value={source}
          onChange={(e) => updateParam('source', e.target.value)}
        >
          <option value="">All sources</option>
          {sources.map((s) => (
            <option key={s.id} value={s.slug}>
              {s.name}
            </option>
          ))}
        </select>
        <input
          type="search"
          aria-label="Search events"
          placeholder="Search type, id, or summary"
          value={q}
          onChange={(e) => updateParam('q', e.target.value)}
        />
      </div>

      <StatusMessage
        loading={loading}
        error={error ? new Error(error) : null}
        loadingText="Loading events..."
        onRetry={() => loadEvents(false)}
      />

      {!loading && !error && events.length === 0 && (
        <p className="empty-state">
          No events match this filter.{' '}
          <button
            type="button"
            className="link-button"
            onClick={() => {
              const next = new URLSearchParams();
              setSearchParams(next);
            }}
          >
            Clear filters
          </button>
        </p>
      )}

      {!loading && !error && events.length > 0 && (
        <>
          <ul className="event-rows" role="list">
            {events.map((event) => (
              <li key={event.id} className={`event-row status-${event.status}`}>
                <Link to={`/events/${event.id}`} className="event-row-link">
                  <span className="event-time">{formatTime(event.receivedAt)}</span>
                  <span className="event-source">{event.sourceName}</span>
                  <span className="event-type">{event.eventType}</span>
                  <span className="event-status">{statusLabel(event.status)}</span>
                  <span className="event-destinations">
                    {event.chips.length === 0
                      ? 'no destinations'
                      : event.chips.map((chip, index) => (
                          <span
                            key={`${chip.destinationSlug}-${chip.status}-${index}`}
                            className={`chip chip-${chip.status}`}
                          >
                            {chip.destinationName}
                          </span>
                        ))}
                  </span>
                </Link>
              </li>
            ))}
          </ul>
          {nextCursor && (
            <button
              type="button"
              className="load-more"
              disabled={loadingMore}
              onClick={() => loadEvents(true, nextCursor)}
            >
              {loadingMore ? 'Loading...' : 'Load more'}
            </button>
          )}
        </>
      )}
    </>
  );
}

function formatTime(value: string): string {
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return value;
  return date.toLocaleString(undefined, {
    month: 'short',
    day: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
  });
}
