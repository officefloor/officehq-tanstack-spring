import { HomePage } from '../../slots/defs/homePage';
import { gradesOf, heldOf, usePeople } from '../people/people';
import { claimDue, format, useRates } from '../rates/rates';
import { useFloor, useLate } from '../settings/settings';
import { counts, useClaims } from './claims';
import { useFigures } from '../locale/locale';

// For every calendar month (YYYY-MM) any claim on the sheet is dated in, its due-total: the due figures of the claims
// dated in that month that count (OPEN, PENDING and SETTLED; not an open one dated within its person's hold, nor a
// deferred one), added up — an n/a figure adds nothing. Months are listed oldest first.
function MonthTotals({ sheet }: { sheet: string }) {
  const fig = useFigures();
  const claims = useClaims(sheet).data ?? [];
  const people = usePeople(sheet).data ?? [];
  const rates = useRates(sheet).data;
  const floor = useFloor(sheet);
  const late = useLate(sheet);
  const totals = new Map<string, bigint>();
  for (const c of claims) totals.set(c.date.slice(0, 7), 0n);
  for (const p of people) {
    const held = heldOf(p);
    const grades = gradesOf(p);
    for (const c of claims) {
      if (c.personId !== p.id || !counts(c, held)) continue;
      const month = c.date.slice(0, 7);
      totals.set(month, (totals.get(month) ?? 0n) + (claimDue(c, grades, rates, floor, late) ?? 0n));
    }
  }
  const months = [...totals.keys()].sort();
  return (
    <section data-testid="month-totals">
      <h2>Due by month</h2>
      <table>
        <thead>
          <tr>
            <th>Month</th>
            <th>Due total</th>
          </tr>
        </thead>
        <tbody>
          {months.map((m) => (
            <tr key={m}>
              <td>{m}</td>
              <td data-testid={`month-${m}-due-total`}>{fig(format(totals.get(m) ?? 0n))}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

export const contribution = HomePage.fill({ order: 41.5, Component: MonthTotals });
