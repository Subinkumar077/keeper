import { useCallback, useEffect, useState } from 'react';
import { useParams } from 'react-router-dom';
import PageHeader from '../components/PageHeader';
import StatusMessage from '../components/StatusMessage';
import { fetchJson } from '../lib/api';
import { usePolling } from '../hooks/usePolling';
import { formatTime, relativeTime, statusLabel } from '../lib/format';
import type { EventDetailResponse } from '../types/api';

export default function EventDetailPage() {
  const { id = '' } = useParams();
  const [data, setData] = useState<EventDetailResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [copied, setCopied] = useState<string | null>(null);
  const [expanded, setExpanded] = useState<Record<string, boolean>>({});
  const [replaying, setReplaying] = useState<string | null>(null);
  const [showFullPayload, setShowFullPayload] = useState(false);

  const load = useCallback(async () => {
    if (!id) return;
    try {
      const result = await fetchJson<EventDetailResponse>(`/api/events/${encodeURIComponent(id)}`);
      setData(result);
      setError(null);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to load event.');
    } finally {
      setLoading(false);
    }
  }, [id]);

  useEffect(() => {
    setLoading(true);
    load();
  }, [load]);

  const isRetrying = data?.deliveries.some((d) => d.status === 'retrying' || d.status === 'in_flight' || d.status === 'pending') ?? false;
  usePolling(load, 3000, isRetrying);

  const copyText = async (key: string, text: string) => {
    try {
      await navigator.clipboard.writeText(text);
      setCopied(key);
      setTimeout(() => setCopied(null), 1500);
    } catch {
      setCopied(null);
    }
  };

  const replay = async (deliveryId: string) => {
    setReplaying(deliveryId);
    try {
      await fetchJson('/api/events/' + encodeURIComponent(id) + '/replay', {
        method: 'POST',
        body: { deliveryIds: [deliveryId] },
      });
      await load();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Replay failed.');
    } finally {
      setReplaying(null);
    }
  };

  if (loading) return <StatusMessage loading error={null} loadingText="Loading event..." />;
  if (error) return <StatusMessage loading={false} error={new Error(error)} loadingText="Loading event..." onRetry={load} />;
  if (!data) return null;

  const { event, deliveries } = data;
  const payloadLines = event.payloadRaw.split('\n');
  const collapsed = payloadLines.length > 12 && !showFullPayload;
  const payloadShown = collapsed ? payloadLines.slice(0, 12).join('\n') : event.payloadRaw;

  return (
    <>
      <PageHeader title={event.eventType} description={event.sourceName} />
      <section className="event-header">
        <div>
          <span className="label">Received</span>
          <span title={event.receivedAt}>{relativeTime(event.receivedAt)} ({formatTime(event.receivedAt)})</span>
        </div>
        <div>
          <span className="label">Event id</span>
          <code>{event.id}</code>
          <button type="button" className="link-button" onClick={() => copyText('event-id', event.id)}>
            {copied === 'event-id' ? 'Copied' : 'Copy'}
          </button>
        </div>
        {event.summaryRef && (
          <div>
            <span className="label">Summary</span>
            <span>{event.summaryRef}</span>
          </div>
        )}
        {event.externalEventId && (
          <div>
            <span className="label">External id</span>
            <code>{event.externalEventId}</code>
          </div>
        )}
        <div>
          <span className="label">Size</span>
          <span>{event.payloadBytes} bytes</span>
        </div>
      </section>

      <section className="deliveries">
        <h2>Deliveries</h2>
        {deliveries.map((delivery) => (
          <article key={delivery.id} className={`delivery-card status-${delivery.status}`}>
            <header className="delivery-header">
              <div>
                <strong>{delivery.destinationName}</strong>
                <span className="muted"> {delivery.destinationKind}</span>
              </div>
              <div className="delivery-state">
                <span className={`chip chip-${delivery.status}`}>{statusLabel(delivery.status)}</span>
                {delivery.recovered && <span className="chip chip-succeeded">recovered</span>}
              </div>
            </header>
            <div className="delivery-meta">
              <span>Attempt {delivery.attemptCount} of {delivery.maxAttempts}</span>
              {delivery.nextAttemptAt && delivery.status !== 'succeeded' && delivery.status !== 'failed' && (
                <span>next retry {relativeTime(delivery.nextAttemptAt)}</span>
              )}
              {delivery.lastHttpStatus != null && <span>last HTTP {delivery.lastHttpStatus}</span>}
              {delivery.lastDurationMs != null && <span>{delivery.lastDurationMs}ms</span>}
              {delivery.lastError && <span className="error-text">{delivery.lastError}</span>}
            </div>
            {delivery.status === 'failed' && (
              <button
                type="button"
                disabled={replaying === delivery.id}
                onClick={() => replay(delivery.id)}
              >
                {replaying === delivery.id ? 'Replaying...' : 'Replay'}
              </button>
            )}
            <button
              type="button"
              className="link-button"
              aria-expanded={!!expanded[delivery.id]}
              onClick={() => setExpanded((prev) => ({ ...prev, [delivery.id]: !prev[delivery.id] }))}
            >
              {expanded[delivery.id] ? 'Hide attempts' : `Show ${delivery.attempts.length} attempt${delivery.attempts.length === 1 ? '' : 's'}`}
            </button>
            {expanded[delivery.id] && (
              <ol className="attempt-list">
                {delivery.attempts.map((attempt) => (
                  <li key={attempt.attemptNumber}>
                    <div className="attempt-row">
                      <span>#{attempt.attemptNumber}</span>
                      <span>{formatTime(attempt.startedAt)}</span>
                      <span className={`chip chip-${attempt.outcome}`}>{attempt.outcome}</span>
                      {attempt.httpStatus != null && <span>HTTP {attempt.httpStatus}</span>}
                      <span>{attempt.durationMs}ms</span>
                    </div>
                    {attempt.errorMessage && <p className="error-text">{attempt.errorMessage}</p>}
                    {attempt.responseSnippet && (
                      <pre className="mono-block">{attempt.responseSnippet}</pre>
                    )}
                  </li>
                ))}
              </ol>
            )}
          </article>
        ))}
      </section>

      <section>
        <h2>Payload</h2>
        <div className="payload-actions">
          <button type="button" className="link-button" onClick={() => copyText('payload', event.payloadRaw)}>
            {copied === 'payload' ? 'Copied' : 'Copy raw'}
          </button>
        </div>
        <pre className="mono-block payload-block">{payloadShown}</pre>
        {collapsed && (
          <button type="button" className="link-button" onClick={() => setShowFullPayload(true)}>
            Show full payload ({payloadLines.length} lines)
          </button>
        )}
      </section>

      {Object.keys(event.headers).length > 0 && (
        <section>
          <h2>Headers</h2>
          <table className="data-table">
            <tbody>
              {Object.entries(event.headers).map(([key, value]) => (
                <tr key={key}>
                  <th>{key}</th>
                  <td>{String(value)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </section>
      )}
    </>
  );
}
