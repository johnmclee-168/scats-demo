// Open alerts list. New alerts are announced through a polite live region so screen-reader users
// hear about a region link loss without moving focus.
import { useEffect, useRef, useState } from 'react';
import type { Alert } from '../model';

export function AlertsPanel({ alerts, error }: { alerts: Alert[] | undefined; error?: Error }) {
  const seen = useRef<Set<string> | null>(null);
  const [announcement, setAnnouncement] = useState('');

  useEffect(() => {
    if (!alerts) return;
    if (seen.current === null) {
      seen.current = new Set(alerts.map((a) => a.alertId));
      return;
    }
    const fresh = alerts.filter((a) => !seen.current!.has(a.alertId));
    fresh.forEach((a) => seen.current!.add(a.alertId));
    if (fresh.length === 1) setAnnouncement(`New alert: ${fresh[0]!.type} at ${fresh[0]!.siteId}`);
    else if (fresh.length > 1) setAnnouncement(`${fresh.length} new alerts, including ${fresh[0]!.type} at ${fresh[0]!.siteId}`);
  }, [alerts]);

  return (
    <section className="alerts" aria-labelledby="alerts-heading">
      <h2 id="alerts-heading">Open alerts {alerts ? `(${alerts.length})` : ''}</h2>
      <p className="sr-only" role="status" aria-live="polite">
        {announcement}
      </p>
      {error && <p role="alert">Could not load alerts: {error.message}</p>}
      {alerts && alerts.length === 0 && <p>No open alerts.</p>}
      {alerts && alerts.length > 0 && (
        <ul>
          {alerts.slice(0, 50).map((a) => (
            <li key={a.alertId} className={`alert alert-${a.severity.toLowerCase()}`}>
              <strong>{a.type}</strong> at {a.siteId}
              {a.detail ? ` (${a.detail})` : ''} since <time dateTime={a.openedAt}>{new Date(a.openedAt).toLocaleTimeString('en-AU')}</time>
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}
