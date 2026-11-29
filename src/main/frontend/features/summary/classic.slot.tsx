import { HomePage } from '../../slots/defs/homePage';
import { counts, useClaims } from '../claims/claims';
import { gradesOf, heldOf, usePeople, type Person } from '../people/people';
import { usePeriods, type Period } from '../periods/periods';
import { claimDue, format, hundredths, useRates, type Late, type OnDate, type Rate } from '../rates/rates';
import { personDue, useDueCap } from '../rates/due.slot';
import type { Claim } from '../claims/claims';
import { useFloor, useLate } from '../settings/settings';
import { useSheetToday } from '../sheet/today';
import { useFigures } from '../locale/locale';

/** A person's classic due-total for a period, in hundredths: once closed (or soft-closed), the figure fixed for them
 *  then; otherwise the due figures of their claims due by a date inside it that count by their status now. */
function classicPersonPeriodDue(p: Period, person: Person, claims: Claim[], rates: Rate[] | undefined, floor: OnDate,
                                late: Late): bigint {
  if (p.closed || p.softClosed) {
    const fixed = p.closedFigures?.[String(person.id)];
    return fixed === undefined ? 0n : hundredths(fixed);
  }
  const held = heldOf(person);
  const grades = gradesOf(person);
  return claims
    .filter((c) => c.personId === person.id && counts(c, held) && p.from <= c.dueBy && c.dueBy <= p.to)
    .reduce((s, c) => s + (claimDue(c, grades, rates, floor, late) ?? 0n), 0n);
}

// The classic summary, beside the summary: per period, its due-total counting each claim by its status now (a closed
// period shows the figure fixed when it closed); and the sheet's due-total untrimmed — everyone's due-total added up.
function ClassicSummary({ sheet }: { sheet: string }) {
  const fig = useFigures();
  const people = usePeople(sheet).data ?? [];
  const claims = useClaims(sheet).data ?? [];
  const periods = usePeriods(sheet).data ?? [];
  const rates = useRates(sheet).data;
  const today = useSheetToday(sheet);
  const floor = useFloor(sheet);
  const late = useLate(sheet);
  const cap = useDueCap(sheet);
  const total = people.reduce((s, x) => s + (personDue(x, claims, rates, today, floor, late, cap, people) ?? 0n), 0n);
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
                {fig(format(people.reduce((s, x) => s + classicPersonPeriodDue(p, x, claims, rates, floor, late), 0n)))}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
      <p>
        Due total: <strong data-testid="classic-due-total">{fig(format(total))}</strong>
      </p>
    </section>
  );
}

export const contribution = HomePage.fill({ order: 41, Component: ClassicSummary });
