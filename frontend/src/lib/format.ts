export function formatTime(value: string | null): string {
  if (!value) return 'never';
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return value;
  return date.toLocaleString(undefined, {
    month: 'short',
    day: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
    second: '2-digit',
  });
}

export function relativeTime(value: string | null): string {
  if (!value) return 'never';
  const timestamp = Date.parse(value);
  if (!Number.isFinite(timestamp)) return value;
  const seconds = Math.floor((Date.now() - timestamp) / 1000);
  if (seconds < 5) return 'just now';
  if (seconds < 60) return `${seconds}s ago`;
  const minutes = Math.floor(seconds / 60);
  if (minutes < 60) return `${minutes}m ago`;
  const hours = Math.floor(minutes / 60);
  if (hours < 24) return `${hours}h ago`;
  const days = Math.floor(hours / 24);
  return `${days}d ago`;
}

export function statusLabel(status: string): string {
  switch (status) {
    case 'needs_attention':
      return 'needs you';
    case 'recovering':
      return 'recovering';
    case 'delivered':
      return 'delivered';
    case 'no_destinations':
      return 'no destinations';
    case 'succeeded':
      return 'delivered';
    case 'failed':
      return 'failed';
    case 'retrying':
      return 'retrying';
    case 'pending':
      return 'pending';
    case 'in_flight':
      return 'in flight';
    case 'timeout':
      return 'timeout';
    default:
      return status;
  }
}

export function truncate(text: string, max: number): string {
  if (text.length <= max) return text;
  return `${text.slice(0, max)}...`;
}
