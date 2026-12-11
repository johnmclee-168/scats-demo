// Site detail: summary (mode, LGA, heartbeat, faulty detectors), approaches and detectors, a 48-hour
// counts chart for one detector (with an equivalent text summary and data table), and the site's
// operator notes. Operators can add a note; the Idempotency-Key is kept until the write succeeds,
// so a retry after a network error never adds the note twice.
import { useEffect, useRef, useState, type FormEvent } from 'react';
import { usePolling } from '../hooks';
import { addNote, fetchCounts, fetchNotes, fetchSiteDetail, fetchSiteStatus } from '../api/sites';
import type { TokenProvider } from '../api/client';
import { ModeBadge } from './ModeBadge';
import { ageText, countsChart, dateTimeOf, timeOf } from '../format';

const CHART = { w: 320, h: 90 };
const MAX_NOTE = 2000;

export function SiteDetailPanel({
  siteId,
  baseUrl,
  token,
  canOperate,
  onClose,
  pollMs = 10_000,
  now = () => new Date(),
}: {
  siteId: string;
  baseUrl: string;
  token: TokenProvider;
  canOperate: boolean;
  onClose: () => void;
  pollMs?: number;
  now?: () => Date;
}) {
  const heading = useRef<HTMLHeadingElement>(null);
  const detail = usePolling(() => fetchSiteDetail(baseUrl, token, siteId), pollMs, [siteId]);
  const status = usePolling(() => fetchSiteStatus(baseUrl, token, siteId), pollMs, [siteId]);
  const notes = usePolling(() => fetchNotes(baseUrl, token, siteId), pollMs * 3, [siteId]);

  const detectors = detail.data?.approaches.flatMap((a) => a.detectors.map((d) => ({ ...d, direction: a.direction }))) ?? [];
  const [detectorId, setDetectorId] = useState('');
  const chosen = detectorId || detectors.find((d) => d.strategic)?.detectorId || detectors[0]?.detectorId || '';
  const counts = usePolling(
    () => (chosen ? fetchCounts(baseUrl, token, chosen, now()) : Promise.resolve([])),
    pollMs * 6,
    [chosen],
  );

  const [text, setText] = useState('');
  const [saving, setSaving] = useState(false);
  const [noteError, setNoteError] = useState('');
  const [noteStatus, setNoteStatus] = useState('');
  const idempotencyKey = useRef<string>(crypto.randomUUID());

  useEffect(() => {
    heading.current?.focus();
    setDetectorId('');
    setText('');
    setNoteError('');
    setNoteStatus('');
    idempotencyKey.current = crypto.randomUUID();
  }, [siteId]);

  const submit = async (e: FormEvent) => {
    e.preventDefault();
    if (!text.trim()) {
      setNoteError('Enter a note first.');
      return;
    }
    setSaving(true);
    setNoteError('');
    try {
      await addNote(baseUrl, token, siteId, text.trim(), idempotencyKey.current);
      idempotencyKey.current = crypto.randomUUID();
      setText('');
      setNoteStatus('Note added.');
      notes.reload();
    } catch (err) {
      setNoteError(`Could not add the note: ${(err as Error).message}`);
    } finally {
      setSaving(false);
    }
  };

  const site = detail.data?.site;
  const chart = countsChart(counts.data ?? [], CHART.w, CHART.h);
  const recent = [...(counts.data ?? [])].sort((a, b) => b.intervalStart.localeCompare(a.intervalStart)).slice(0, 12);

  return (
    <section className="panel site-detail" aria-labelledby="site-detail-heading" data-testid="site-detail">
      <div className="panel-head">
        <h2 id="site-detail-heading" ref={heading} tabIndex={-1}>
          {siteId}
          {site ? `: ${site.name}` : ''}
        </h2>
        <button type="button" onClick={onClose} aria-label={`Close details for ${siteId}`}>
          Close
        </button>
      </div>
      {detail.error && <p role="alert">Could not load the site: {detail.error.message}</p>}
      {site && (
        <dl className="facts">
          <dt>Mode</dt>
          <dd>
            <ModeBadge mode={site.mode} /> since {timeOf(site.modeSince)}
          </dd>
          <dt>Region</dt>
          <dd>{site.regionId}</dd>
          <dt>LGA</dt>
          <dd>{site.lga ?? 'Pending'}</dd>
          <dt>Last heartbeat</dt>
          <dd>{status.data ? ageText(status.data.lastHeartbeatAt, now()) : '…'}</dd>
          <dt>Open alerts</dt>
          <dd>{site.openAlerts}</dd>
          <dt>Faulty detectors</dt>
          <dd>{status.data?.faultyDetectors ?? site.faultyDetectors}</dd>
        </dl>
      )}

      {detail.data && (
        <>
          <h3>Approaches and detectors</h3>
          <table className="compact">
            <thead>
              <tr>
                <th scope="col">Approach</th>
                <th scope="col">Detectors</th>
              </tr>
            </thead>
            <tbody>
              {detail.data.approaches.map((a) => (
                <tr key={a.approachId}>
                  <th scope="row">
                    {a.approachId.split('-').pop()} ({a.direction})
                  </th>
                  <td>{a.detectors.map((d) => `${d.detectorId.split('-').pop()}${d.strategic ? ' (strategic)' : ''}`).join(', ')}</td>
                </tr>
              ))}
            </tbody>
          </table>

          <h3>Detector counts, last 48 hours</h3>
          <label htmlFor="detector-select">Detector </label>
          <select id="detector-select" value={chosen} onChange={(e) => setDetectorId(e.target.value)}>
            {detectors.map((d) => (
              <option key={d.detectorId} value={d.detectorId}>
                {d.detectorId} ({d.direction}
                {d.strategic ? ', strategic' : ''})
              </option>
            ))}
          </select>
          {counts.error && <p role="alert">Could not load counts: {counts.error.message}</p>}
          <figure className="counts-chart">
            <svg viewBox={`0 0 ${CHART.w} ${CHART.h}`} width="100%" height={CHART.h} role="img" aria-labelledby="counts-summary">
              <polyline points={chart.points} fill="none" stroke="#1f56a0" strokeWidth="1.5" />
            </svg>
            <figcaption id="counts-summary">{counts.data ? chart.summary : 'Loading counts…'}</figcaption>
          </figure>
          {recent.length > 0 && (
            <details>
              <summary>Latest intervals as a table</summary>
              <table className="compact">
                <thead>
                  <tr>
                    <th scope="col">Start</th>
                    <th scope="col">Volume</th>
                    <th scope="col">Occupancy %</th>
                    <th scope="col">DS</th>
                  </tr>
                </thead>
                <tbody>
                  {recent.map((c) => (
                    <tr key={c.intervalStart}>
                      <th scope="row">{timeOf(c.intervalStart)}</th>
                      <td>{c.volume}</td>
                      <td>{c.occupancyPct}</td>
                      <td>{c.ds ?? '—'}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </details>
          )}
        </>
      )}

      <h3>Operator notes</h3>
      {notes.error && <p role="alert">Could not load notes: {notes.error.message}</p>}
      {canOperate && (
        <form className="note-form" onSubmit={(e) => void submit(e)}>
          <label htmlFor="note-text">New note</label>
          <textarea id="note-text" value={text} maxLength={MAX_NOTE} rows={3} onChange={(e) => setText(e.target.value)} />
          <button type="submit" disabled={saving}>
            {saving ? 'Adding…' : 'Add note'}
          </button>
          {noteError && <p role="alert">{noteError}</p>}
          <p role="status" className="sr-only">
            {noteStatus}
          </p>
        </form>
      )}
      {notes.data && notes.data.length === 0 && <p>No notes yet.</p>}
      {notes.data && notes.data.length > 0 && (
        <ul className="notes" data-testid="site-notes">
          {notes.data.map((n) => (
            <li key={n.noteId}>
              <p>{n.text}</p>
              <small>
                {n.authorName ?? 'unknown author'}, <time dateTime={n.createdAt}>{dateTimeOf(n.createdAt)}</time>
              </small>
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}
