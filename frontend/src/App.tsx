import { Navigate, Route, Routes } from 'react-router-dom';
import AppShell from './components/AppShell';
import DestinationsPage from './pages/DestinationsPage';
import EventDetailPage from './pages/EventDetailPage';
import EventsPage from './pages/EventsPage';
import OutagesPage from './pages/OutagesPage';
import SandboxPage from './pages/SandboxPage';

export default function App() {
  return (
    <Routes>
      <Route path="/" element={<Navigate to="/events" replace />} />
      <Route element={<AppShell />}>
        <Route path="/events" element={<EventsPage />} />
        <Route path="/events/:id" element={<EventDetailPage />} />
        <Route path="/outages" element={<OutagesPage />} />
        <Route path="/destinations" element={<DestinationsPage />} />
        <Route path="/sandbox" element={<SandboxPage />} />
      </Route>
      <Route path="*" element={<Navigate to="/events" replace />} />
    </Routes>
  );
}
