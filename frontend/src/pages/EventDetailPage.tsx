import { useParams } from 'react-router-dom';
import PageHeader from '../components/PageHeader';
import StatusMessage from '../components/StatusMessage';
import { useApi } from '../hooks/useApi';

interface EventDetailResponse {
  event: {
    eventType: string;
  };
}

export default function EventDetailPage() {
  const { id = '' } = useParams();
  const { data, loading, error, reload } = useApi<EventDetailResponse>(
    `/api/events/${encodeURIComponent(id)}`,
  );

  return (
    <>
      <PageHeader
        title="Event detail"
        description="Delivery history for this webhook event."
      />
      <StatusMessage
        loading={loading}
        error={error}
        loadingText="Loading event..."
        onRetry={reload}
      />
      {data && <p className="data-line">Event type: {data.event.eventType}</p>}
    </>
  );
}
