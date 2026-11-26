import { SheetBody } from '../../slots/defs/sheetBody';
import { gradeOn, holdsOf, usePeople } from '../people/usePeople';
import { claimDue, sumSkippingNa, useLate, useRates } from '../rates/useRates';
import { useSettings } from '../access/useAccess';
import { counts, useClaims } from './useClaims';

// For every calendar month (yyyy-mm) any claim on the sheet is dated in: the due of the claims
// dated in that month that count, added up (skipping n/a). Months are listed oldest first.
function MonthTotals({ sheetId }: { sheetId: string; user: string }) {
  const claims = useClaims(sheetId);
  const people = usePeople(sheetId);
  const rates = useRates(sheetId);
  const floor = useSettings(sheetId).data?.floor;
  const late = useLate(sheetId);
  const byId = new Map((people.data ?? []).map((p) => [p.id, p]));
  const holds = holdsOf(people.data);
  const all = (claims.data ?? []).filter((c) => byId.has(c.personId));
  const months = [...new Set(all.map((c) => c.date.slice(0, 7)))].sort();
  const counted = all.filter((c) => counts(c, holds));
  const totals = months.map((month) => ({
    month,
    total: sumSkippingNa(
      counted
        .filter((c) => c.date.startsWith(month))
        .map((c) => claimDue(c, rates.data, gradeOn(byId.get(c.personId)!, c.date), floor, late)),
    ),
  }));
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
          {totals.map(({ month, total }) => (
            <tr key={month} data-testid={`month-${month}`}>
              <td>{month}</td>
              <td data-testid={`month-${month}-due-total`}>{total}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 33, Component: MonthTotals });
