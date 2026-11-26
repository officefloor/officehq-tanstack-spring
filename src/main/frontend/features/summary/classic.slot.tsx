import { useFigure } from '../locale/useLocale';
import { SheetBody } from '../../slots/defs/sheetBody';
import { dueTotalOf } from '../claims/dueTotal';
import { claimDue } from '../claims/figure';
import type { FloorOn, Late } from '../claims/figure';
import type { Claim } from '../claims/useClaims';
import { counts, useClaims } from '../claims/useClaims';
import type { Person } from '../people/usePeople';
import { usePeople } from '../people/usePeople';
import type { Period } from '../periods/usePeriods';
import { usePeriods } from '../periods/usePeriods';
import type { Rate } from '../rates/useRates';
import { hundredths, showHundredths, useRates } from '../rates/useRates';
import { useFloor, useLate } from '../settings/useSettings';
import { useSheetToday } from '../sheet/useSheet';

/**
 * A period's classic due-total, in hundredths: while the period is closed (or soft-closed), the figure
 * fixed then; else the due (late charge included) of the claims due by a day in it that count by the
 * status each has now (OPEN, PENDING and SETTLED count; holds, deferrals and retirement as everywhere).
 */
export function classicPeriodDue(period: Period, claims: Claim[], people: Person[], rates: Rate[] | undefined,
                                 floor: FloorOn, late: Late): bigint {
  if (period.closed || period.softClosed) {
    if (period.closedTotal !== null && period.closedTotal !== undefined) return hundredths(period.closedTotal);
    return Object.values(period.personTotals ?? {}).reduce((sum, t) => sum + hundredths(t), 0n);
  }
  const byId = new Map(people.map((p) => [p.id, p]));
  let due = 0n;
  for (const c of claims) {
    const person = byId.get(c.personId);
    if (person === undefined || c.dueBy < period.from || period.to < c.dueBy) continue;
    if (!counts(c, person, late.today)) continue;
    due += claimDue(c, person, rates, floor, late) ?? 0n;
  }
  return due;
}

/**
 * The classic summary, shown beside the summary: per period, its classic due-total
 * ({@link classicPeriodDue}); and the sheet's due-total with no trimming (everyone's due-total added
 * up, an n/a due-total adding nothing).
 */
function ClassicSummary({ sheetId }: { sheetId: string }) {
  const fig = useFigure();
  const people = usePeople(sheetId).data ?? [];
  const claims = useClaims(sheetId).data ?? [];
  const periods = usePeriods(sheetId).data ?? [];
  const rates = useRates(sheetId).data;
  const today = useSheetToday(sheetId);
  const floor = useFloor(sheetId);
  const late = useLate(sheetId, today);

  const dueTotal = people.reduce((sum, p) => sum + (dueTotalOf(p, claims, rates, today, floor, late, people) ?? 0n), 0n);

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
            <tr key={p.id}>
              <td>{p.name}</td>
              <td data-testid={`classic-period-${p.name}-due-total`}>
                {fig(showHundredths(classicPeriodDue(p, claims, people, rates, floor, late)))}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
      <p>
        Due total: <span data-testid="classic-due-total">{fig(showHundredths(dueTotal))}</span>
      </p>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 25.5, Component: ClassicSummary });
