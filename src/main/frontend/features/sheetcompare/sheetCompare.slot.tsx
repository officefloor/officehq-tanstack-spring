import { useEffect, useState } from 'react';
import { useMutation } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { SheetMain } from '../../slots/defs/sheetMain';

/**
 * Sheet comparison: a sheet id box and a button comparing this sheet with that one, one line per
 * grade of this sheet as `<grade> <this sheet's summary due-total> <the other sheet's>` (0.00 for
 * a grade the other sheet has no one on). A sheet that does not exist gives no lines. It reads the
 * store as it stands now (or as of the screen's as-of date); it writes nothing. The lines are
 * cleared while a comparison runs, so two comparisons with the same result are still told apart.
 */
function SheetCompare({ sheetId }: { sheetId: string; user: string }) {
  const [other, setOther] = useState('');
  const [lines, setLines] = useState<string[]>([]);
  useEffect(() => setLines([]), [sheetId]);
  const compare = useMutation({
    mutationFn: (id: string) =>
      getJson<string[]>(
        `/api/sheets/${encodeURIComponent(sheetId)}/compare?other=${encodeURIComponent(id)}`,
      ),
    onMutate: () => setLines([]),
    onSuccess: (data) => setLines(data),
  });
  return (
    <section data-testid="compare-panel">
      <h2>Compare with another sheet</h2>
      <input
        data-testid="compare-sheet"
        placeholder="Other sheet id"
        value={other}
        onChange={(e) => {
          setOther(e.target.value);
          compare.reset();
        }}
      />{' '}
      <button type="button" data-testid="compare" disabled={compare.isPending} onClick={() => compare.mutate(other)}>
        Compare
      </button>
      {compare.isError && (
        <span role="alert" data-testid="compare-error">
          {compare.error.message}
        </span>
      )}
      <ul data-testid="compare-lines">
        {lines.map((l) => (
          <li key={l} data-testid="compare-line">
            {l}
          </li>
        ))}
      </ul>
    </section>
  );
}

export const contribution = SheetMain.fill({ order: 26.7, Component: SheetCompare });
