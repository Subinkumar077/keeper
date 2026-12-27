import PageHeader from '../components/PageHeader';
import StatusMessage from '../components/StatusMessage';
import { useApi } from '../hooks/useApi';

interface EventsPageResponse {
  items: unknown[];
  nextCursor: string | null;
}

export default function EventsPage() {
  const { data, loading, error, reload } = useApi<EventsPageResponse>(
    '/api/events?limit=5',
  );

  return (
    <>
      <PageHeader
        title="Events"
        description="Recent webhook events received by Keeper."
      />
      <StatusMessage
        loading={loading}
        error={error}
        loadingText="Loading events..."
        onRetry={reload}
      />
      {data && (
        <p className="data-line">
          The API returned {data.items.length} event{data.items.length === 1 ? '' : 's'} in this page.
          {data.nextCursor ? ' More results are available.' : ''}
        </p>
      )}
    </>
  );
}
