import PageHeader from '../components/PageHeader';
import StatusMessage from '../components/StatusMessage';
import { useApi } from '../hooks/useApi';

interface DestinationView {
  id: string;
}

export default function DestinationsPage() {
  const { data, loading, error, reload } = useApi<DestinationView[]>(
    '/api/destinations',
  );

  return (
    <>
      <PageHeader
        title="Destinations"
        description="Webhook endpoints that receive events from connected sources."
      />
      <StatusMessage
        loading={loading}
        error={error}
        loadingText="Loading destinations..."
        onRetry={reload}
      />
      {data && (
        <p className="data-line">
          The destinations endpoint returned {data.length} destination{data.length === 1 ? '' : 's'}.
        </p>
      )}
    </>
  );
}
