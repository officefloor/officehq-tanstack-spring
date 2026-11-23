import { SheetMain } from '../../slots/defs/sheetMain';
import { countsFor, useClaims } from '../claims/claims';
import type { Claim } from '../claims/claims';
import { usePeople } from '../people/people';
import type { Person } from '../people/people';
import { usePeriods } from '../periods/periods';
import type { Period } from '../periods/periods';
import { countingFigure, showHundredths, useCap, useFloor, useRateOn } from '../rates/rates';
import type { FloorOn, RateOn } from '../rates/rates';
import { personDue } from '../rates/rates.slot';
import { useSheetToday } from '../sheet/sheetToday';
import { useLate, withLate } from '../terms/terms';
import type { Late } from '../terms/terms';

/** A period's classic due-total: the figures (with late charges, as shown now) of the claims whose
 *  due-by falls in it, each counted by its status now ({@link countsFor}: OPEN, PENDING and SETTLED). */
export function classicPeriodDue(period: Period, claims: Claim[], people: Person[], rate: RateOn, floor: FloorOn, late: Late): bigint {
  const byId = new Map(people.map((p) => [p.id, p]));
  let total = 0n;
  for (const c of claims) {
    const person = byId.get(c.personId);
    if (person === undefined || c.dueBy < period.from || c.dueBy > period.to) continue;
    if (!countsFor(c, person)) continue;
    total += withLate(c, countingFigure(c, person, rate, late.roundsBy), late, floor) ?? 0n;
  }
  return total;
}

/**
 * The classic summary, shown beside the summary: per period, its due-total counting each claim by
 * its status now (a closed period shows the figure fixed when it closed); and the sheet's due-total
 * with no trimming — everyone's due-total added up, skipping n/a.
 */
function ClassicSummary({ sheetId, user }: { sheetId: string; user: string }) {
  const people = usePeople(sheetId).data ?? [];
  const claims = useClaims(sheetId).data ?? [];
  const periods = usePeriods(sheetId).data ?? [];
  const rate = useRateOn(sheetId);
  const today = useSheetToday(sheetId, user);
  const floor = useFloor(sheetId);
  const late = useLate(sheetId, user);
  const cap = useCap(sheetId);

  const dueTotal = people.reduce((acc, p) => acc + (personDue(p, claims, rate, today, floor, late, cap, people) ?? 0n), 0n);

  return (
    <section data-testid="classic-summary">
      <h2>Classic summary</h2>
      <table data-testid="classic-periods">
        <thead>
          <tr>
            <th>Period</th>
            <th>Due total</th>
          </tr>
        </thead>
        <tbody>
          {periods.map((p) => (
            <tr key={p.id} data-testid={`classic-period-${p.name}`}>
              <td>{p.name}</td>
              <td data-testid={`classic-period-${p.name}-due-total`}>
                {p.closedTotal ?? showHundredths(classicPeriodDue(p, claims, people, rate, floor, late))}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
      <p>
        Due total: <strong data-testid="classic-due-total">{showHundredths(dueTotal)}</strong>
      </p>
    </section>
  );
}

export const contribution = SheetMain.fill({ order: 26.5, Component: ClassicSummary });
