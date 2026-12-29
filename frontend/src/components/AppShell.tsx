import { NavLink, Outlet } from 'react-router-dom';
import { version as appVersion } from '../../package.json';
import StatusMessage from './StatusMessage';
import { useApi } from '../hooks/useApi';
import { API_BASE_LABEL } from '../lib/api';

interface ApiSummary {
  deliveriesFailedUnrecovered: number;
  lastEventAt: string | null;
  needsAttention: { destinationSlug: string }[];
}

function formatRelativeTime(value: string): string {
  const timestamp = Date.parse(value);
  if (!Number.isFinite(timestamp)) {
    return 'time unavailable';
  }

  const elapsedMinutes = Math.floor(Math.max(0, Date.now() - timestamp) / 60_000);
  if (elapsedMinutes < 1) {
    return 'just now';
  }
  if (elapsedMinutes < 60) {
    return `${elapsedMinutes} minute${elapsedMinutes === 1 ? '' : 's'} ago`;
  }

  const elapsedHours = Math.floor(elapsedMinutes / 60);
  if (elapsedHours < 24) {
    return `${elapsedHours} hour${elapsedHours === 1 ? '' : 's'} ago`;
  }

  const elapsedDays = Math.floor(elapsedHours / 24);
  return `${elapsedDays} day${elapsedDays === 1 ? '' : 's'} ago`;
}

export default function AppShell() {
  const summary = useApi<ApiSummary>('/api/summary');
  const attentionDestination = summary.data?.needsAttention[0]?.destinationSlug;
  const needsYouPath = attentionDestination
    ? `/outages?destination=${encodeURIComponent(attentionDestination)}`
    : '/outages';

  return (
    <div className="app-frame">
      <header className="site-header">
        <div className="site-header-inner">
          <NavLink className="brand" to="/events">Keeper</NavLink>
          <nav className="primary-nav" aria-label="Primary navigation">
            <NavLink to="/events">Events</NavLink>
            <NavLink to="/outages">Outages</NavLink>
            <NavLink to="/destinations">Destinations</NavLink>
            <NavLink to="/sandbox">Sandbox</NavLink>
          </nav>
          <div className="header-summary" aria-live="polite">
            {summary.data ? (
              <>
                <span>
                  {summary.data.lastEventAt
                    ? `Last event ${formatRelativeTime(summary.data.lastEventAt)}`
                    : 'No events received yet'}
                </span>
                {summary.data.deliveriesFailedUnrecovered > 0 && (
                  <NavLink className="needs-you-link" to={needsYouPath}>
                    {summary.data.deliveriesFailedUnrecovered} need you
                  </NavLink>
                )}
              </>
            ) : (
              <StatusMessage
                loading={summary.loading}
                error={summary.error}
                loadingText="Loading summary..."
                onRetry={summary.reload}
              />
            )}
          </div>
        </div>
      </header>

      <main className="page-container">
        <Outlet />
      </main>

      <footer className="site-footer">
        <div className="site-footer-inner">
          Version {appVersion} | API base: {API_BASE_LABEL}
        </div>
      </footer>
    </div>
  );
}
