import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { SheetPanels } from '../../slots/defs/sheetPanels';

const ISO_DATE = /^\d{4}-\d{2}-\d{2}$/;

/**
 * Compares two snapshot dates: one line per person, in list order, `<name> <then> <now>` — the
 * due-totals of the SNAPSHOTs written when the sheet's today was changed away from the from-date
 * and the to-date (or the due-total now when the to-date is blank).
 */
function SnapshotCompare({ sheet }: { user: string; sheet: string }) {
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [error, setError] = useState('');
  const compare = useMutation({
    mutationFn: ({ from, to }: { from: string; to: string }) => {
      const q = new URLSearchParams();
      if (from) q.set('from', from);
      if (to) q.set('to', to);
      return getJson<string[]>(`/api/sheets/${encodeURIComponent(sheet)}/snapshot-compare?${q}`);
    },
    onError: () => setError('Could not compare those dates.'),
  });

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    compare.reset();
    const f = from.trim();
    const t = to.trim();
    if ((f && !ISO_DATE.test(f)) || (t && !ISO_DATE.test(t))) {
      setError('Type a date as YYYY-MM-DD.');
      return;
    }
    compare.mutate({ from: f, to: t });
  };

  return (
    <section>
      <h3>Compare snapshots</h3>
      <form onSubmit={submit} data-testid="snapshot-compare-form">
        From:{' '}
        <input
          data-testid="snapshot-from"
          placeholder="YYYY-MM-DD"
          value={from}
          onChange={(e) => {
            setFrom(e.target.value);
            setError('');
          }}
        />{' '}
        To:{' '}
        <input
          data-testid="snapshot-to"
          placeholder="YYYY-MM-DD (blank: now)"
          value={to}
          onChange={(e) => {
            setTo(e.target.value);
            setError('');
          }}
        />{' '}
        <button type="submit" data-testid="snapshot-compare">
          Compare
        </button>
      </form>
      {error && (
        <p role="alert" data-testid="snapshot-compare-error">
          {error}
        </p>
      )}
      <ul>
        {(compare.data ?? []).map((line, i) => (
          <li key={i} data-testid="snapshot-line">
            {line}
          </li>
        ))}
      </ul>
    </section>
  );
}

export const contribution = SheetPanels.fill({ order: 15.2, Component: SnapshotCompare });
