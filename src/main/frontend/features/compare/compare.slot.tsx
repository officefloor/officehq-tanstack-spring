import { useState } from 'react';
import { getCurrentJson } from '../../api/http';
import { SheetView } from '../../slots/defs/sheetView';
import { usePeople } from '../people/usePeople';
import { useDueTotals } from '../rates/rates.slot';
import { money } from '../rates/useRates';
import { useGradeCodes } from '../grades/useGrades';

/** Another sheet's per-grade due-totals as its summary shows them; `exists` false for a sheet never loaded. */
type OtherDues = { exists: boolean; grades: Record<string, string> };

/**
 * Compares this sheet with another, by id: one line per grade of this sheet — the grade, this
 * sheet's summary due-total for it, the other sheet's (0.00 when no one is on it there). A sheet
 * that does not exist gives no lines (and is not made by looking).
 */
function Compare({ sheetId }: { sheetId: string }) {
  const [other, setOther] = useState('');
  const [result, setResult] = useState<OtherDues | null>(null);
  const people = usePeople(sheetId).data ?? [];
  const GRADES = useGradeCodes(sheetId);
  const dueOfPerson = useDueTotals(sheetId);
  const active = people.filter((p) => !p.retired);
  const ownDue = (g: string) =>
    active.filter((p) => p.grade === g).reduce((sum, p) => sum + (dueOfPerson(p.id) ?? 0n), 0n);

  const compare = async () => {
    setResult(null);
    const id = other.trim();
    if (id === '') return;
    try {
      setResult(await getCurrentJson<OtherDues>(`/api/sheets/${encodeURIComponent(id)}/grade-due-totals`));
    } catch {
      setResult({ exists: false, grades: {} });
    }
  };

  return (
    <section data-testid="compare-section">
      <h2>Compare with another sheet</h2>
      <input data-testid="compare-sheet" value={other} onChange={(e) => setOther(e.target.value)} placeholder="Sheet id" />
      <button data-testid="compare" type="button" onClick={compare}>
        Compare
      </button>
      {result?.exists && (
        <ul>
          {GRADES.map((g) => (
            <li key={g} data-testid="compare-line">
              {`${g} ${money(ownDue(g))} ${result.grades[g] ?? '0.00'}`}
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}

export const contribution = SheetView.fill({ order: 27, Component: Compare });
