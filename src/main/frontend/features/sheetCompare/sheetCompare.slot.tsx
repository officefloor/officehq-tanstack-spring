import { useState } from 'react';
import { SheetBody } from '../../slots/defs/sheetBody';
import { useSheetCompare } from './sheetCompare';

/** Compare this sheet with another, by grade: `<grade> <this sheet's due-total> <the other's>`. */
function SheetCompare({ sheet }: { sheet: string }) {
  const compare = useSheetCompare(sheet);
  const [other, setOther] = useState('');
  return (
    <section data-testid="sheet-compare-panel">
      <h2>Compare with another sheet</h2>
      <form
        onSubmit={(e) => {
          e.preventDefault();
          compare.reset();
          compare.mutate(other);
        }}
      >
        <label>
          Sheet{' '}
          <input
            data-testid="compare-sheet"
            value={other}
            onChange={(e) => {
              setOther(e.target.value);
              compare.reset();
            }}
          />
        </label>{' '}
        <button type="submit" data-testid="compare" disabled={compare.isPending}>
          Compare
        </button>
        {compare.isError && <p data-testid="compare-error">Could not compare.</p>}
      </form>
      <ol data-testid="compare-lines">
        {(compare.data ?? []).map((line, i) => (
          <li key={i} data-testid="compare-line">
            {line}
          </li>
        ))}
      </ol>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 41, Component: SheetCompare });
