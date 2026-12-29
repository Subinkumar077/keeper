interface StatusMessageProps {
  loading: boolean;
  error: Error | null;
  loadingText: string;
  onRetry?: () => void;
}

export default function StatusMessage({
  loading,
  error,
  loadingText,
  onRetry,
}: StatusMessageProps) {
  if (loading) {
    return (
      <p className="status-message status-loading" role="status">
        {loadingText}
      </p>
    );
  }

  if (error) {
    return (
      <div className="status-message status-error" role="alert">
        <p>{error.message}</p>
        {onRetry && <button type="button" onClick={onRetry}>Retry</button>}
      </div>
    );
  }

  return null;
}
