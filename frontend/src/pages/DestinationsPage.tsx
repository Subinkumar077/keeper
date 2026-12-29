import { useCallback, useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import PageHeader from '../components/PageHeader';
import StatusMessage from '../components/StatusMessage';
import { fetchJson } from '../lib/api';
import { relativeTime } from '../lib/format';
import type { DestinationView } from '../types/api';

const SIM_MODES = ['healthy', 'fail', 'slow'] as const;

export default function DestinationsPage() {
  const [destinations, setDestinations] = useState<DestinationView[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [editing, setEditing] = useState<string | null>(null);
  const [form, setForm] = useState<Partial<DestinationView>>({});
  const [saving, setSaving] = useState(false);
  const [saveError, setSaveError] = useState<string | null>(null);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const data = await fetchJson<DestinationView[]>('/api/destinations');
      setDestinations(data);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to load destinations.');
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    load();
  }, [load]);

  const startEdit = (destination: DestinationView) => {
    setEditing(destination.id);
    setForm({
      name: destination.name,
      targetUrl: destination.targetUrl,
      maxAttempts: destination.maxAttempts,
      timeoutMs: destination.timeoutMs,
      maxInFlight: destination.maxInFlight,
      simMode: destination.simMode,
      simStatusCode: destination.simStatusCode,
      simDelayMs: destination.simDelayMs,
    });
    setSaveError(null);
  };

  const saveEdit = async (id: string) => {
    setSaving(true);
    setSaveError(null);
    try {
      await fetchJson(`/api/destinations/${id}`, {
        method: 'PATCH',
        body: {
          name: form.name,
          targetUrl: form.targetUrl,
          maxAttempts: form.maxAttempts,
          timeoutMs: form.timeoutMs,
          maxInFlight: form.maxInFlight,
          simMode: form.simMode,
          simStatusCode: form.simStatusCode,
          simDelayMs: form.simDelayMs,
        },
      });
      setEditing(null);
      await load();
    } catch (err) {
      setSaveError(err instanceof Error ? err.message : 'Save failed.');
    } finally {
      setSaving(false);
    }
  };

  const togglePause = async (destination: DestinationView) => {
    try {
      await fetchJson(`/api/destinations/${destination.id}`, {
        method: 'PATCH',
        body: { isPaused: !destination.isPaused },
      });
      await load();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Update failed.');
    }
  };

  const setSimMode = async (destination: DestinationView, mode: string) => {
    try {
      await fetchJson(`/api/destinations/${destination.id}`, {
        method: 'PATCH',
        body: { simMode: mode },
      });
      await load();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Update failed.');
    }
  };

  if (loading) return <StatusMessage loading error={null} loadingText="Loading destinations..." />;
  if (error) return <StatusMessage loading={false} error={new Error(error)} loadingText="Loading destinations..." onRetry={load} />;

  return (
    <>
      <PageHeader title="Destinations" description="Where Keeper delivers events." />
      <ul className="destination-list">
        {destinations.map((destination) => (
          <li key={destination.id} className="destination-card">
            <div className="destination-header">
              <div>
                <strong>{destination.name}</strong>
                <span className="muted"> {destination.slug}</span>
              </div>
              <div className="destination-state">
                {destination.isPaused && <span className="chip chip-failed">paused</span>}
                {destination.kind === 'simulated' && (
                  <span className="chip">mock: {destination.simMode}</span>
                )}
                <span className="chip chip-retrying">
                  {destination.counts.retrying + destination.counts.failedUnrecovered} open
                </span>
              </div>
            </div>
            <div className="destination-meta">
              <span>{destination.kind === 'simulated' ? 'Built-in test app' : destination.targetUrl}</span>
              <span>timeout {destination.timeoutMs}ms</span>
              <span>max {destination.maxAttempts} attempts</span>
              <span>{destination.counts.succeededWindow} delivered in 24h</span>
            </div>
            {destination.kind === 'simulated' && (
              <div className="mock-buttons">
                {SIM_MODES.map((mode) => (
                  <button
                    key={mode}
                    type="button"
                    className={destination.simMode === mode ? 'filter-active' : ''}
                    onClick={() => setSimMode(destination, mode)}
                  >
                    {mode}
                  </button>
                ))}
                {destination.simMode === 'slow' && (
                  <input
                    type="number"
                    aria-label="Slow delay ms"
                    value={destination.simDelayMs}
                    onChange={async (e) => {
                      await fetchJson(`/api/destinations/${destination.id}`, {
                        method: 'PATCH',
                        body: { simDelayMs: Number(e.target.value) },
                      });
                      await load();
                    }}
                  />
                )}
                {destination.simMode === 'fail' && (
                  <input
                    type="number"
                    aria-label="Fail status code"
                    value={destination.simStatusCode}
                    onChange={async (e) => {
                      await fetchJson(`/api/destinations/${destination.id}`, {
                        method: 'PATCH',
                        body: { simStatusCode: Number(e.target.value) },
                      });
                      await load();
                    }}
                  />
                )}
              </div>
            )}
            <div className="destination-actions">
              <button type="button" onClick={() => togglePause(destination)}>
                {destination.isPaused ? 'Resume' : 'Pause'}
              </button>
              <button type="button" onClick={() => startEdit(destination)}>
                Edit
              </button>
              <Link to={`/outages?destination=${destination.slug}`}>Outage report</Link>
            </div>
            {editing === destination.id && (
              <form
                className="edit-form"
                onSubmit={(e) => {
                  e.preventDefault();
                  saveEdit(destination.id);
                }}
              >
                <label>
                  Name
                  <input
                    value={form.name ?? ''}
                    onChange={(e) => setForm({ ...form, name: e.target.value })}
                  />
                </label>
                {destination.kind !== 'simulated' && (
                  <label>
                    URL
                    <input
                      value={form.targetUrl ?? ''}
                      onChange={(e) => setForm({ ...form, targetUrl: e.target.value })}
                    />
                  </label>
                )}
                <label>
                  Max attempts
                  <input
                    type="number"
                    value={form.maxAttempts ?? 0}
                    onChange={(e) => setForm({ ...form, maxAttempts: Number(e.target.value) })}
                  />
                </label>
                <label>
                  Timeout ms
                  <input
                    type="number"
                    value={form.timeoutMs ?? 0}
                    onChange={(e) => setForm({ ...form, timeoutMs: Number(e.target.value) })}
                  />
                </label>
                <label>
                  Max in flight
                  <input
                    type="number"
                    value={form.maxInFlight ?? 0}
                    onChange={(e) => setForm({ ...form, maxInFlight: Number(e.target.value) })}
                  />
                </label>
                {saveError && <p className="error-text">{saveError}</p>}
                <div className="form-actions">
                  <button type="submit" disabled={saving}>
                    {saving ? 'Saving...' : 'Save'}
                  </button>
                  <button type="button" onClick={() => setEditing(null)}>
                    Cancel
                  </button>
                </div>
              </form>
            )}
            <p className="muted small">Updated {relativeTime(destination.updatedAt)}</p>
          </li>
        ))}
      </ul>
    </>
  );
}
