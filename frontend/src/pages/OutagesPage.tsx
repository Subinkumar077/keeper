import { useCallback, useEffect, useMemo, useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import PageHeader from '../components/PageHeader';
import StatusMessage from '../components/StatusMessage';
import { fetchJson } from '../lib/api';
import { formatTime } from '../lib/format';
import type { DestinationView, OutageResponse } from '../types/api';

const PRESETS = [
  { label: 'Last 1h', hours: 1 },
  { label: 'Last 6h', hours: 6 },
  { label: 'Last 24h', hours: 24 },
] as const;

export default function OutagesPage() {
  const [searchParams, setSearchParams] = useSearchParams();
  const [destinations, setDestinations] = useState<DestinationView[]>([]);
  const [destinationSlug, setDestinationSlug] = useState(searchParams.get('destination') ?? '');
  const [hours, setHours] = useState(24);
  const [customFrom, setCustomFrom] = useState('');
  const [customTo, setCustomTo] = useState('');
  const [includeRecovered, setIncludeRecovered] = useState(false);
  const [report, setReport] = useState<OutageResponse | null>(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [replaying, setReplaying] = useState(false);
  const [copied, setCopied] = useState(false);

  const toIso = (value: string) => (value ? new Date(value).toISOString() : '');

  const range = useMemo(() => {
    const to = customTo ? toIso(customTo) : new Date().toISOString();
    const from = customFrom
      ? toIso(customFrom)
      : new Date(Date.now() - hours * 60 * 60 * 1000).toISOString();
    return { from, to };
  }, [customFrom, customTo, hours]);

  useEffect(() => {
    fetchJson<DestinationView[]>('/api/destinations')
      .then((data) => {
        setDestinations(data);
        if (!destinationSlug && data.length > 0) {
          const needsAttention = data.find(
            (destination) => destination.counts.failedUnrecovered > 0 || destination.counts.retrying > 0,
          );
          setDestinationSlug((needsAttention ?? data[0]).slug);
        }
      })
      .catch(() => setDestinations([]));
  }, [destinationSlug]);

  const loadReport = useCallback(async () => {
    if (!destinationSlug) return;
    setLoading(true);
    setError(null);
    try {
      const params = new URLSearchParams();
      params.set('destinationSlug', destinationSlug);
      params.set('from', range.from);
      params.set('to', range.to);
      params.set('includeRecovered', String(includeRecovered));
      const data = await fetchJson<OutageResponse>(`/api/outages?${params.toString()}`);
      setReport(data);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to load outage report.');
    } finally {
      setLoading(false);
    }
  }, [destinationSlug, range.from, range.to, includeRecovered]);

  useEffect(() => {
    loadReport();
  }, [loadReport]);

  const replayAll = async () => {
    if (!report) return;
    if (report.stillFailingNow === 0) return;
    if (!globalThis.confirm(`Replay ${report.stillFailingNow} failed deliveries?`)) return;
    setReplaying(true);
    try {
      await fetchJson('/api/outages/replay', {
        method: 'POST',
        body: {
          destinationSlug,
          from: range.from,
          to: range.to,
          includeRecovered: false,
        },
      });
      await loadReport();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Replay failed.');
    } finally {
      setReplaying(false);
    }
  };

  const copySummary = async () => {
    if (!report) return;
    const stillFailing = report.stillFailingNow;
    const text = `${report.destination.name} was failing from ${formatTime(report.from)} to ${formatTime(report.to)} UTC. ${report.affectedCount} events were held. ${report.recoveredCount} delivered after replay. ${stillFailing} still failing.`;
    try {
      await navigator.clipboard.writeText(text);
      setCopied(true);
      setTimeout(() => setCopied(false), 1500);
    } catch {
      setCopied(false);
    }
  };

  useEffect(() => {
    const destinationFromUrl = searchParams.get('destination');
    if (destinationFromUrl && destinationFromUrl !== destinationSlug) {
      setDestinationSlug(destinationFromUrl);
    }
  }, [searchParams, destinationSlug]);

  return (
    <>
      <PageHeader title="Outage report" description="What a destination missed, and how to get it back." />
      <div className="filter-row">
        <select
          aria-label="Destination"
          value={destinationSlug}
          onChange={(e) => {
            setDestinationSlug(e.target.value);
            setSearchParams({ destination: e.target.value });
          }}
        >
          {destinations.map((d) => (
            <option key={d.id} value={d.slug}>
              {d.name}
            </option>
          ))}
        </select>
        <div className="filter-group">
          {PRESETS.map((preset) => (
            <button
              key={preset.label}
              type="button"
              className={hours === preset.hours && !customFrom && !customTo ? 'filter-active' : ''}
              onClick={() => {
                setHours(preset.hours);
                setCustomFrom('');
                setCustomTo('');
              }}
            >
              {preset.label}
            </button>
          ))}
        </div>
        <input
          type="datetime-local"
          aria-label="From"
          value={customFrom}
          onChange={(e) => setCustomFrom(e.target.value)}
        />
        <input
          type="datetime-local"
          aria-label="To"
          value={customTo}
          onChange={(e) => setCustomTo(e.target.value)}
        />
        <label className="checkbox-label">
          <input
            type="checkbox"
            checked={includeRecovered}
            onChange={(e) => setIncludeRecovered(e.target.checked)}
          />
          Show recovered
        </label>
      </div>

      <StatusMessage loading={loading} error={error ? new Error(error) : null} loadingText="Loading report..." onRetry={loadReport} />

      {report && (
        <>
          <section className="summary-strip">
            <span>
              <strong>{report.affectedCount}</strong> affected
            </span>
            <span>
              <strong>{report.recoveredCount}</strong> recovered
            </span>
            <span>
              <strong>{report.stillFailingNow}</strong> still failing
            </span>
            <span>
              {formatTime(report.from)} to {formatTime(report.to)}
            </span>
          </section>

          <div className="page-header-actions">
            <button type="button" onClick={replayAll} disabled={replaying || report.stillFailingNow === 0}>
              {replaying ? 'Replaying...' : `Replay all failed (${report.stillFailingNow})`}
            </button>
            <button type="button" onClick={copySummary}>
              {copied ? 'Copied' : 'Copy summary'}
            </button>
          </div>

          {report.items.length === 0 ? (
            <p className="empty-state">No failed or retrying deliveries in this window.</p>
          ) : (
            <ul className="event-rows">
              {report.items.map((item) => (
                <li key={item.deliveryId} className={`event-row status-${item.status}`}>
                  <Link to={`/events/${item.eventId}`} className="event-row-link">
                    <span className="event-time">{formatTime(item.receivedAt)}</span>
                    <span className="event-source">{item.eventType}</span>
                    <span className="event-type">{item.summaryRef ?? item.externalEventId ?? ''}</span>
                    <span className="event-status">
                      {item.status}
                      {item.recovered ? ' (recovered)' : ''}
                    </span>
                    <span className="event-destinations">
                      attempt {item.attemptCount}/{item.maxAttempts}
                      {item.lastHttpStatus != null ? ` HTTP ${item.lastHttpStatus}` : ''}
                    </span>
                  </Link>
                </li>
              ))}
            </ul>
          )}
        </>
      )}
    </>
  );
}
