import { HomeMain } from '../../slots/defs/homeMain';
import { gradeOn, usePeople } from '../people/people';
import { counts, heldIds, useClaims } from '../claims/claims';
import { claimDue, sumKnown, useRates } from '../rates/rates';
import { useSheetFloor, useSheetLate } from '../sheet/sheet';
import { useFig } from '../locale/locale';

// The sheet's due-total per calendar month, for every month (yyyy-mm) any claim on the sheet is
// dated in, whatever its status, oldest first: the due figures (as each claim's row shows it) of
// the claims dated in that month that count, added up (an n/a adds nothing; 0.00 with none).

function MonthTotals() {
  const fig = useFig();
  const people = usePeople();
  const claims = useClaims();
  const rates = useRates();
  const floor = useSheetFloor();
  const late = useSheetLate();
  const ready = people.isSuccess && claims.isSuccess && rates.isSuccess && floor !== '' && late !== undefined;
  if (!ready) return <section data-testid="month-totals" />;

  const held = heldIds(people.data);
  const byId = new Map(people.data.map((p) => [p.id, p]));
  const months = [...new Set(claims.data.map((c) => c.date.slice(0, 7)))].sort();
  const counted = claims.data.filter((c) => byId.has(c.personId) && counts(c, held));
  return (
    <section data-testid="month-totals">
      <h2>Due by month</h2>
      <table>
        <tbody>
          {months.map((month) => {
            const due = sumKnown(
              counted
                .filter((c) => c.date.startsWith(month))
                .map((c) => claimDue(c, gradeOn(byId.get(c.personId)!, c.date), rates.data, floor, late)),
            );
            return (
              <tr key={month} data-testid={`month-${month}`}>
                <td>{month}</td>
                <td data-testid={`month-${month}-due-total`}>{fig(due)}</td>
              </tr>
            );
          })}
        </tbody>
      </table>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 29, Component: MonthTotals });
