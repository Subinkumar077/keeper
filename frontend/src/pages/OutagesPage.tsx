import PageHeader from '../components/PageHeader';
import StatusMessage from '../components/StatusMessage';
import { useApi } from '../hooks/useApi';

interface SourceView {
  id: string;
}

export default function OutagesPage() {
  const { data, loading, error, reload } = useApi<SourceView[]>('/api/sources');

  return (
    <>
      <PageHeader
        title="Outages"
        description="Source catalog data used to trace webhook outages."
      />
      <StatusMessage
        loading={loading}
        error={error}
        loadingText="Loading sources..."
        onRetry={reload}
      />
      {data && (
        <p className="data-line">
          The sources endpoint returned {data.length} source{data.length === 1 ? '' : 's'}.
        </p>
      )}
    </>
  );
}
