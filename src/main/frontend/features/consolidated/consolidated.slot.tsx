import { Fig } from '../locale/locale';
import { HomeMain } from '../../slots/defs/homeMain';
import { fromCents } from '../rates/rates';
import { useConsolidatedFigures } from './consolidated';
import type { Figures } from './consolidated';
import { useSheetGrades } from '../grades/grades';
import { STATUSES, distinctPeople, trimmedSum } from '../claims/totals';

// The consolidated figures over the sheet and all its descendants: the number of people, each
// counted once across the tree (people whose names or aliases match, as names are compared, are one
// person); the due- and overdue-totals, every person's figure over the tree (each as their own sheet
// shows it, at its own today, as the store holds it now) added up, leaving out the single highest
// and the single lowest when three or more have one; per grade, the due-totals of the people on that grade
// (retired people left out), and per status, the count of claims in it, each added up over the
// tree. A sheet with no children shows its own figures.
function Consolidated({ sheetId }: { sheetId: string }) {
  const all = useConsolidatedFigures(sheetId).data;
  const own = useSheetGrades(sheetId);
  // The sheet's own grades, then any other a sheet of the tree has a figure for.
  const grades = [...own, ...[...new Set((all ?? []).flatMap((x) => Object.keys(x.gradeCents)))].filter((g) => !own.includes(g))];
  const sum = (f: (x: Figures) => bigint) =>
    all === undefined ? undefined : all.reduce((a, x) => a + f(x), 0n);
  const count = all === undefined ? undefined : distinctPeople(all.flatMap((x) => x.names));
  const due = all === undefined ? undefined : trimmedSum(all.flatMap((x) => x.dueFigures));
  const late = all === undefined ? undefined : trimmedSum(all.flatMap((x) => x.overdueFigures));
  const settled = all === undefined ? undefined : trimmedSum(all.flatMap((x) => x.settledFigures));
  const open = all === undefined ? undefined : trimmedSum(all.flatMap((x) => x.openFigures));
  const cut = all === undefined ? undefined : trimmedSum(all.flatMap((x) => x.cutFigures));
  return (
    <section data-testid="consolidated">
      Consolidated (this sheet and its descendants): people{' '}
      <strong data-testid="consolidated-people-count">{count === undefined ? '' : count.toString()}</strong>
      {' · '}Due: <strong data-testid="consolidated-due-total"><Fig v={due === undefined ? '' : fromCents(due)} /></strong>
      {' · '}Overdue: <strong data-testid="consolidated-overdue-total"><Fig v={late === undefined ? '' : fromCents(late)} /></strong>
      {' · '}Settled: <strong data-testid="consolidated-settled-total"><Fig v={settled === undefined ? '' : fromCents(settled)} /></strong>
      {' · '}Open: <strong data-testid="consolidated-open-total"><Fig v={open === undefined ? '' : fromCents(open)} /></strong>
      {' · '}Cut: <strong data-testid="consolidated-cut-total"><Fig v={cut === undefined ? '' : fromCents(cut)} /></strong>
      <table data-testid="consolidated-grades">
        <thead>
          <tr><th>Grade</th><th>Due total</th></tr>
        </thead>
        <tbody>
          {grades.map((g) => {
            const v = sum((x) => x.gradeCents[g] ?? 0n);
            return (
              <tr key={g}>
                <td>{g}</td>
                <td data-testid={`consolidated-grade-${g}-due-total`}><Fig v={v === undefined ? '' : fromCents(v)} /></td>
              </tr>
            );
          })}
        </tbody>
      </table>
      <table data-testid="consolidated-statuses">
        <thead>
          <tr><th>Status</th><th>Claims</th></tr>
        </thead>
        <tbody>
          {STATUSES.map((s) => {
            const v = sum((x) => BigInt(x.statusCounts[s] ?? 0));
            return (
              <tr key={s}>
                <td>{s}</td>
                <td data-testid={`consolidated-status-${s}-count`}>{v === undefined ? '' : v.toString()}</td>
              </tr>
            );
          })}
        </tbody>
      </table>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 0.5, Component: Consolidated });
