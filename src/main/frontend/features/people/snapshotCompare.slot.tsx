import { useState } from 'react';
import { SheetBody } from '../../slots/defs/sheetBody';
import { useSnapshotCompare } from './snapshotCompare';

/** Compare two snapshot dates: per person in list order, `<name> <then> <now>`, where `then` is their
 *  due-total in the snapshot taken when the sheet's today left the from-date, and `now` the one taken
 *  when it left the to-date (their due-total now when the to-date is blank). */
function SnapshotCompare({ sheet }: { sheet: string }) {
  const compare = useSnapshotCompare(sheet);
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  return (
    <section data-testid="snapshot-compare-panel">
      <h2>Compare snapshots</h2>
      <form
        onSubmit={(e) => {
          e.preventDefault();
          compare.reset();
          compare.mutate({ from, to });
        }}
      >
        <label>
          From{' '}
          <input
            data-testid="snapshot-from"
            placeholder="YYYY-MM-DD"
            size={10}
            value={from}
            onChange={(e) => {
              setFrom(e.target.value);
              compare.reset();
            }}
          />
        </label>{' '}
        <label>
          To{' '}
          <input
            data-testid="snapshot-to"
            placeholder="YYYY-MM-DD"
            size={10}
            value={to}
            onChange={(e) => {
              setTo(e.target.value);
              compare.reset();
            }}
          />
        </label>{' '}
        <button type="submit" data-testid="snapshot-compare" disabled={compare.isPending}>
          Compare
        </button>
        {compare.isError && <p data-testid="snapshot-compare-error">Could not compare.</p>}
      </form>
      <ol data-testid="snapshot-lines">
        {(compare.data ?? []).map((line, i) => (
          <li key={i} data-testid="snapshot-line">
            {line}
          </li>
        ))}
      </ol>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 40, Component: SnapshotCompare });
