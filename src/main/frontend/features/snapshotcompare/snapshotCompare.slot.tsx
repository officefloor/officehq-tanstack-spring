import { useState } from 'react';
import { useMutation } from '@tanstack/react-query';
import { SheetMain } from '../../slots/defs/sheetMain';
import { fetchSnapshotCompare } from './snapshotCompare';

/** Compare two snapshot dates, per person in list order. It writes nothing. */
function SnapshotComparePanel({ sheetId }: { sheetId: string; user: string }) {
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [lines, setLines] = useState<string[]>([]);
  const compare = useMutation({
    mutationFn: () => fetchSnapshotCompare(sheetId, from, to),
    onMutate: () => setLines([]),
    onSuccess: (data) => setLines(data),
  });
  return (
    <section data-testid="snapshot-compare-panel">
      <h2>Compare snapshots</h2>
      <label>
        From <input type="date" data-testid="snapshot-from" value={from} onChange={(e) => setFrom(e.target.value)} />
      </label>{' '}
      <label>
        To <input type="date" data-testid="snapshot-to" value={to} onChange={(e) => setTo(e.target.value)} />
      </label>{' '}
      <button type="button" data-testid="snapshot-compare" disabled={compare.isPending} onClick={() => compare.mutate()}>
        Compare
      </button>
      {compare.isError && (
        <span role="alert" data-testid="snapshot-compare-error">
          The snapshots could not be compared.
        </span>
      )}
      <ul>
        {lines.map((line, i) => (
          <li key={i} data-testid="snapshot-line">
            {line}
          </li>
        ))}
      </ul>
    </section>
  );
}

export const contribution = SheetMain.fill({ order: 93, Component: SnapshotComparePanel });
