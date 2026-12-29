import { useEffect, useState } from 'react';
import PageHeader from '../components/PageHeader';
import StatusMessage from '../components/StatusMessage';
import { fetchJson } from '../lib/api';
import type { DestinationView, SourceView } from '../types/api';

const PRESETS = ['payment_succeeded', 'payment_failed', 'order_created', 'push', 'unknown_shape', 'invalid_json'];

export default function SandboxPage() {
  const [sources, setSources] = useState<SourceView[]>([]);
  const [destinations, setDestinations] = useState<DestinationView[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [sourceSlug, setSourceSlug] = useState('');
  const [preset, setPreset] = useState(PRESETS[0]);
  const [sending, setSending] = useState(false);
  const [result, setResult] = useState<string | null>(null);

  const load = async () => {
    setLoading(true);
    setError(null);
    try {
      const [s, d] = await Promise.all([
        fetchJson<SourceView[]>('/api/sources'),
        fetchJson<DestinationView[]>('/api/destinations'),
      ]);
      setSources(s);
      setDestinations(d);
      if (s.length > 0 && !sourceSlug) setSourceSlug(s[0].slug);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to load sandbox data.');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    load();
  }, []);

  const sendSample = async () => {
    setSending(true);
    setResult(null);
    try {
      const response = await fetchJson<{ eventId: string; deliveries: number }, { sourceSlug: string; preset: string }>('/api/demo/sample', {
        method: 'POST',
        body: { sourceSlug, preset },
      });
      setResult(`Accepted event ${response.eventId} with ${response.deliveries} deliveries.`);
    } catch (err) {
      setResult(err instanceof Error ? err.message : 'Send failed.');
    } finally {
      setSending(false);
    }
  };

  if (loading) return <StatusMessage loading error={null} loadingText="Loading sandbox..." />;
  if (error) return <StatusMessage loading={false} error={new Error(error)} loadingText="Loading sandbox..." onRetry={load} />;

  const selectedSource = sources.find((s) => s.slug === sourceSlug);

  return (
    <>
      <PageHeader title="Sandbox" description="Send sample events and control the built-in test apps." />
      <section className="sandbox-send">
        <h2>Send a sample event</h2>
        <div className="filter-row">
          <select aria-label="Source" value={sourceSlug} onChange={(e) => setSourceSlug(e.target.value)}>
            {sources.map((s) => (
              <option key={s.id} value={s.slug}>
                {s.name}
              </option>
            ))}
          </select>
          <select aria-label="Sample payload" value={preset} onChange={(e) => setPreset(e.target.value)}>
            {PRESETS.map((p) => (
              <option key={p} value={p}>
                {p}
              </option>
            ))}
          </select>
          <button type="button" onClick={sendSample} disabled={sending || !sourceSlug}>
            {sending ? 'Sending...' : 'Send sample event'}
          </button>
        </div>
        {result && <p className="data-line">{result}</p>}
      </section>

      {selectedSource && (
        <section>
          <h2>Curl command</h2>
          <pre className="mono-block">{`curl -X POST http://localhost:8080/api/ingest/${selectedSource.slug} \\\n  -H "X-Keeper-Token: ${selectedSource.ingestToken}" \\\n  -H "Content-Type: application/json" \\\n  -d '{"id":"demo-1","type":"payment_intent.succeeded"}'`}</pre>
          <p className="muted small">Token is a demo value. Do not reuse in production.</p>
        </section>
      )}

      <section>
        <h2>Test apps</h2>
        <ul className="destination-list">
          {destinations
            .filter((d) => d.kind === 'simulated')
            .map((destination) => (
              <li key={destination.id} className="destination-card">
                <div className="destination-header">
                  <strong>{destination.name}</strong>
                  <span className="chip">mock: {destination.simMode}</span>
                </div>
                <p className="muted small">
                  Current behaviour applies to the next delivery. Switch to slow, send events, and watch them queue.
                </p>
              </li>
            ))}
        </ul>
        <p className="muted small">Change mock behaviour on the Destinations page.</p>
      </section>
    </>
  );
}
