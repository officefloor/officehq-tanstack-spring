import { useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { getJson } from '../../api/http';
import { HomePage } from '../../slots/defs/homePage';
import { useSheetFigures } from '../header/header.slot';
import { useFigures } from '../locale/locale';
import { useGrades, type Grade } from '../people/people';
import { format } from '../rates/rates';

/** What the last press of compare asked for: the other sheet, whether it exists, and which press it was. */
type Target = { other: string; exists: boolean; press: number };

// The lines, one per grade of this sheet: the grade, this sheet's summary due-total for it and the other sheet's
// (0.00 when the other sheet has no one on it). Shown once both sheets' figures are read.
function Lines({ sheet, other }: { sheet: string; other: string }) {
  const grades = useGrades(sheet);
  const fig = useFigures();
  const mine = useSheetFigures(sheet);
  const theirs = useSheetFigures(other);
  if (!mine.loaded || !theirs.loaded) return null;
  const due = (g: Grade, f: Record<Grade, bigint>) => fig(format(f[g] ?? 0n));
  return (
    <ul data-testid="compare-lines">
      {grades.map((g) => (
        <li key={g} data-testid="compare-line">
          {`${g} ${due(g, mine.gradeDue)} ${due(g, theirs.gradeDue)}`}
        </li>
      ))}
    </ul>
  );
}

// Compare this sheet with another by id: per grade of this sheet, its summary due-total next to the other sheet's.
// A sheet that was never loaded gives no lines (and asking does not start it). Each press re-reads the other sheet
// from the store; the old lines are gone while it does.
function Compare({ sheet }: { sheet: string }) {
  const qc = useQueryClient();
  const [other, setOther] = useState('');
  const [target, setTarget] = useState<Target | undefined>(undefined);
  const [error, setError] = useState('');

  const compare = async () => {
    const id = other.trim();
    const press = (target?.press ?? 0) + 1;
    setTarget(undefined);
    setError('');
    if (id === '') {
      setTarget({ other: id, exists: false, press });
      return;
    }
    try {
      const exists = await getJson<boolean>(`/api/sheets/${encodeURIComponent(id)}/exists`);
      if (exists) await qc.invalidateQueries({ queryKey: ['sheet', id], refetchType: 'all' });
      setTarget({ other: id, exists, press });
    } catch {
      setError('Could not compare with that sheet.');
    }
  };

  return (
    <section data-testid="compare-section">
      <h2>Compare with another sheet</h2>
      <input
        data-testid="compare-sheet"
        value={other}
        placeholder="Sheet id"
        onChange={(e) => {
          setOther(e.target.value);
          setError('');
        }}
      />
      <button data-testid="compare" type="button" onClick={() => void compare()}>
        Compare
      </button>
      {error && <span data-testid="compare-error">{error}</span>}
      {target?.exists && <Lines key={target.press} sheet={sheet} other={target.other} />}
    </section>
  );
}

export const contribution = HomePage.fill({ order: 40.5, Component: Compare });
