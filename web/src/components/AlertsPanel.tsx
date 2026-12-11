// Open alerts list. New alerts are announced through a polite live region so screen-reader users
// hear about a region link loss without moving focus. Each alert's site opens the site details;
// operators can acknowledge an alert with an optional comment (the alert stays open until its
// condition clears, but shows who acknowledged it and when).
import { useEffect, useRef, useState, type FormEvent } from 'react';
import type { Alert } from '../model';
import { timeOf } from '../format';

export function AlertsPanel({
  alerts,
  error,
  canAcknowledge = false,
  onAcknowledge,
  onSelectSite,
}: {
  alerts: Alert[] | undefined;
  error?: Error;
  canAcknowledge?: boolean;
  onAcknowledge?: (alertId: string, comment: string) => Promise<void>;
  onSelectSite?: (siteId: string) => void;
}) {
  const seen = useRef<Set<string> | null>(null);
  const [announcement, setAnnouncement] = useState('');
  const [acking, setAcking] = useState<string | null>(null);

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

  const unacknowledged = alerts?.filter((a) => !a.acknowledgedAt).length ?? 0;

  return (
    <section className="alerts" aria-labelledby="alerts-heading">
      <h2 id="alerts-heading">
        Open alerts {alerts ? `(${alerts.length}${alerts.length ? `, ${unacknowledged} unacknowledged` : ''})` : ''}
      </h2>
      <p className="sr-only" role="status" aria-live="polite">
        {announcement}
      </p>
      {error && <p role="alert">Could not load alerts: {error.message}</p>}
      {alerts && alerts.length === 0 && <p>No open alerts.</p>}
      {alerts && alerts.length > 0 && (
        <ul>
          {alerts.slice(0, 50).map((a) => (
            <li key={a.alertId} className={`alert alert-${a.severity.toLowerCase()}`} data-alert-id={a.alertId}>
              <strong>{a.type}</strong> at{' '}
              {onSelectSite ? (
                <button type="button" className="link-button" onClick={() => onSelectSite(a.siteId)} aria-label={`Show details for ${a.siteId}`}>
                  {a.siteId}
                </button>
              ) : (
                a.siteId
              )}
              {a.detail ? ` (${a.detail})` : ''} since <time dateTime={a.openedAt}>{timeOf(a.openedAt)}</time>
              {a.acknowledgedAt ? (
                <p className="ack">
                  ✓ Acknowledged by {a.acknowledgedBy ?? 'unknown'} at <time dateTime={a.acknowledgedAt}>{timeOf(a.acknowledgedAt)}</time>
                  {a.ackComment ? `: ${a.ackComment}` : ''}
                </p>
              ) : (
                canAcknowledge &&
                onAcknowledge &&
                (acking === a.alertId ? (
                  <AckForm alert={a} onSubmit={onAcknowledge} onDone={() => setAcking(null)} />
                ) : (
                  <div>
                    <button type="button" onClick={() => setAcking(a.alertId)} aria-label={`Acknowledge ${a.type} at ${a.siteId}`}>
                      Acknowledge
                    </button>
                  </div>
                ))
              )}
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}

function AckForm({ alert, onSubmit, onDone }: { alert: Alert; onSubmit: (alertId: string, comment: string) => Promise<void>; onDone: () => void }) {
  const [comment, setComment] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const input = useRef<HTMLInputElement>(null);
  useEffect(() => input.current?.focus(), []);
  const id = `ack-${alert.alertId}`;

  const submit = async (e: FormEvent) => {
    e.preventDefault();
    setBusy(true);
    setError('');
    try {
      await onSubmit(alert.alertId, comment);
      onDone();
    } catch (err) {
      setError(`Could not acknowledge: ${(err as Error).message}`);
      setBusy(false);
    }
  };

  return (
    <form className="ack-form" onSubmit={(e) => void submit(e)}>
      <label htmlFor={id}>Comment (optional)</label>
      <input id={id} ref={input} value={comment} maxLength={500} onChange={(e) => setComment(e.target.value)} />
      <button type="submit" disabled={busy}>
        {busy ? 'Saving…' : 'Confirm acknowledge'}
      </button>
      <button type="button" onClick={onDone}>
        Cancel
      </button>
      {error && <p role="alert">{error}</p>}
    </form>
  );
}
