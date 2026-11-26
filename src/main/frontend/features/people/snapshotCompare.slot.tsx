import { useState } from 'react';
import { getJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { SheetBody } from '../../slots/defs/sheetBody';
import { useFigure } from '../locale/useLocale';

type CompareLine = { name: string; then: string; now: string };

/**
 * Compares two snapshot dates: one line per person, in list order, as `<name> <then> <now>`. `then` is
 * the due-total of the SNAPSHOT written when the sheet's today was changed away from the from-date
 * (empty when there is none); `now` likewise for the to-date, or the person's due-total now when the
 * to-date is blank. Each line is trimmed, so an empty figure leaves no trailing space.
 */
function SnapshotCompare({ sheetId }: { sheetId: string; user: string }) {
  const fig = useFigure();
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [run, submit] = useSubmitOnce({
    mutationFn: (q: { from: string; to: string }) => {
      const params = new URLSearchParams();
      if (q.from.trim()) params.set('from', q.from.trim());
      if (q.to.trim()) params.set('to', q.to.trim());
      return getJson<CompareLine[]>(`/api/sheets/${encodeURIComponent(sheetId)}/snapshot-compare?${params}`, { live: true });
    },
  });

  return (
    <form
      data-testid="snapshot-compare-box"
      onSubmit={(e) => {
        e.preventDefault();
        submit({ from, to });
      }}
    >
      <h3>Compare snapshots</h3>
      From{' '}
      <input data-testid="snapshot-from" type="date" value={from}
             onChange={(e) => { setFrom(e.target.value); run.reset(); }} />{' '}
      To{' '}
      <input data-testid="snapshot-to" type="date" value={to}
             onChange={(e) => { setTo(e.target.value); run.reset(); }} />{' '}
      <button type="submit" data-testid="snapshot-compare" disabled={run.isPending}>
        Compare
      </button>
      {run.isSuccess && (
        <ul>
          {run.data.map((l, i) => (
            <li key={i} data-testid="snapshot-line">{[l.name, fig(l.then), fig(l.now)].join(' ').trim()}</li>
          ))}
        </ul>
      )}
      {run.isError && <p role="alert" data-testid="snapshot-compare-error">The snapshots could not be compared.</p>}
    </form>
  );
}

export const contribution = SheetBody.fill({ order: 14, Component: SnapshotCompare });
