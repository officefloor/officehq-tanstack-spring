import { useState } from 'react';
import { useIsFetching, useQueryClient } from '@tanstack/react-query';
import { SheetBody } from '../../slots/defs/sheetBody';
import { useFigure } from '../locale/useLocale';
import { gradeDueTotals } from '../claims/useSheetTotals';
import { useClaims } from '../claims/useClaims';
import type { Grade } from '../people/usePeople';
import { useGradeEntries, useGrades, usePeople } from '../people/usePeople';
import { showHundredths, useRates } from '../rates/useRates';
import { useFloor, useLate, useSettings } from '../settings/useSettings';
import { useSheet, useSheetToday } from '../sheet/useSheet';

/**
 * A sheet's summary per-grade due-totals (see {@link gradeDueTotals}), once everything they need is read;
 * undefined until then. `exists` is false when the sheet was never used.
 */
function useGradeDues(sheetId: string): { exists: boolean; dues: Record<Grade, bigint> | undefined } {
  const sheet = useSheet(sheetId);
  const people = usePeople(sheetId).data;
  const claims = useClaims(sheetId).data;
  const rates = useRates(sheetId).data;
  const settings = useSettings(sheetId).data;
  const today = useSheetToday(sheetId);
  const floor = useFloor(sheetId);
  const late = useLate(sheetId, today);
  const grades = useGradeEntries(sheetId).data;
  if (sheet.isError) return { exists: false, dues: undefined };
  const ready = sheet.data !== undefined && people !== undefined && claims !== undefined && rates !== undefined
    && settings !== undefined && grades !== undefined;
  return { exists: true, dues: ready ? gradeDueTotals(people, claims, rates, today, floor, late, grades.map((g) => g.grade)) : undefined };
}

/** The comparison lines, `<grade> <this sheet's due-total> <the other's>`, once the other sheet is read afresh. */
function CompareLines({ sheetId, other }: { sheetId: string; other: string }) {
  const fig = useFigure();
  const mine = useGradeDues(sheetId);
  const theirs = useGradeDues(other);
  const grades = useGrades(sheetId);
  const fetching = useIsFetching({ queryKey: ['sheet', other] }) > 0;
  if (fetching || !theirs.exists || theirs.dues === undefined || mine.dues === undefined) return null;
  return (
    <ul>
      {grades.map((g) => (
        <li key={g} data-testid="compare-line">
          {`${g} ${fig(showHundredths(mine.dues![g] ?? 0n))} ${fig(showHundredths(theirs.dues![g] ?? 0n))}`}
        </li>
      ))}
    </ul>
  );
}

/**
 * Compares this sheet with another, by id: one line per grade of this sheet with this sheet's summary
 * due-total for the grade and the other sheet's (0.00 when no one is on it there). A sheet never used
 * gives no lines.
 */
function CompareSheet({ sheetId }: { sheetId: string; user: string }) {
  const queryClient = useQueryClient();
  const [entry, setEntry] = useState('');
  const [run, setRun] = useState<{ other: string; n: number } | undefined>(undefined);

  return (
    <form
      data-testid="compare-sheet-box"
      onSubmit={(e) => {
        e.preventDefault();
        const other = entry.trim();
        if (other === '') {
          setRun(undefined);
          return;
        }
        // Read the other sheet afresh: another user may have changed it since it was last read.
        void queryClient.invalidateQueries({ queryKey: ['sheet', other] });
        setRun((r) => ({ other, n: (r?.n ?? 0) + 1 }));
      }}
    >
      <h3>Compare with sheet</h3>
      <input data-testid="compare-sheet" value={entry}
             onChange={(e) => { setEntry(e.target.value); setRun(undefined); }} />{' '}
      <button type="submit" data-testid="compare">Compare</button>
      {run && <CompareLines key={run.n} sheetId={sheetId} other={run.other} />}
    </form>
  );
}

export const contribution = SheetBody.fill({ order: 25.2, Component: CompareSheet });
