import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation } from '@tanstack/react-query';
import { HomeMain } from '../../slots/defs/homeMain';
import { getJson } from '../../api/http';
import { useCurrentSheet, useCurrentUser } from '../session/session';

// Snapshot comparison: a from-date and a to-date; one line per person in list order,
// "<name> <then> <now>" — `then` the due-total of the SNAPSHOT written when the sheet's today was
// changed away from the from-date (empty when none), `now` likewise for the to-date, or the
// person's due-total now when the to-date is blank. The lines are the server's, already trimmed.

function SnapshotCompare() {
  const [sheet] = useCurrentSheet();
  // a fresh comparison (nothing typed, no old result) for each sheet loaded
  return <SnapshotCompareBox key={sheet} />;
}

function SnapshotCompareBox() {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');

  const compare = useMutation({
    mutationFn: (dates: { from: string; to: string }) =>
      getJson<string[]>(
        `/api/sheets/${encodeURIComponent(sheet)}/people/snapshot-compare?from=${encodeURIComponent(
          dates.from.trim(),
        )}&to=${encodeURIComponent(dates.to.trim())}`,
      ),
  });

  if (!user || !sheet) return null;

  const submit = (e: FormEvent) => {
    e.preventDefault();
    compare.reset();
    compare.mutate({ from, to });
  };

  return (
    <section data-testid="snapshot-compare-panel">
      <form onSubmit={submit}>
        From{' '}
        <input
          data-testid="snapshot-from"
          placeholder="yyyy-mm-dd"
          value={from}
          onChange={(e) => {
            setFrom(e.target.value);
            compare.reset();
          }}
        />{' '}
        to{' '}
        <input
          data-testid="snapshot-to"
          placeholder="yyyy-mm-dd (blank: now)"
          value={to}
          onChange={(e) => {
            setTo(e.target.value);
            compare.reset();
          }}
        />{' '}
        <button type="submit" data-testid="snapshot-compare" disabled={compare.isPending}>
          Compare snapshots
        </button>
        {compare.isError && <span data-testid="snapshot-compare-error">The snapshots could not be compared.</span>}
      </form>
      {compare.isSuccess && (
        <ul>
          {compare.data.map((line, i) => (
            <li key={i} data-testid="snapshot-line">
              {line}
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 32.5, Component: SnapshotCompare });
