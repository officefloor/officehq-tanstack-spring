import { Fig } from '../locale/locale';
import { HomeMain } from '../../slots/defs/homeMain';
import { fromCents } from '../rates/rates';
import { useConsolidatedFigures } from './consolidated';
import type { Figures } from './consolidated';
import { GRADES } from '../people/people';
import { STATUSES } from '../claims/totals';

// The consolidated figures over the sheet and all its descendants: the number of people, and the
// due- and overdue-totals, each sheet's as that sheet shows it (its header, at its own today, as
// the store holds it now), added up; per grade, the due-totals of the people on that grade
// (retired people left out), and per status, the count of claims in it, each added up over the
// tree. A sheet with no children shows its own figures.
function Consolidated({ sheetId }: { sheetId: string }) {
  const all = useConsolidatedFigures(sheetId).data;
  const sum = (f: (x: Figures) => bigint) =>
    all === undefined ? undefined : all.reduce((a, x) => a + f(x), 0n);
  const count = sum((x) => BigInt(x.peopleCount));
  const due = sum((x) => x.dueCents);
  const late = sum((x) => x.overdueCents);
  return (
    <section data-testid="consolidated">
      Consolidated (this sheet and its descendants): people{' '}
      <strong data-testid="consolidated-people-count">{count === undefined ? '' : count.toString()}</strong>
      {' · '}Due: <strong data-testid="consolidated-due-total"><Fig v={due === undefined ? '' : fromCents(due)} /></strong>
      {' · '}Overdue: <strong data-testid="consolidated-overdue-total"><Fig v={late === undefined ? '' : fromCents(late)} /></strong>
      <table data-testid="consolidated-grades">
        <thead>
          <tr><th>Grade</th><th>Due total</th></tr>
        </thead>
        <tbody>
          {GRADES.map((g) => {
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
