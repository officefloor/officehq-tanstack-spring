import { SheetView } from '../../slots/defs/sheetView';
import { gradeOn, usePeople } from '../people/usePeople';
import { money, useClaimDue } from '../rates/useRates';
import { countsLive, heldIdsOf, useClaims } from './useClaims';
import { Fig } from '../locale/Fig';

/**
 * For every calendar month (yyyy-mm) any claim on the sheet is dated in, its due-total: the dues
 * shown of the claims dated in that month that count live (n/a ones add nothing); a month whose
 * claims all count for nothing shows 0.00.
 */
function MonthTotals({ sheetId }: { sheetId: string }) {
  const claims = useClaims(sheetId).data ?? [];
  const people = usePeople(sheetId).data ?? [];
  const dueOfClaim = useClaimDue(sheetId);
  const heldIds = heldIdsOf(people);
  const totals = new Map<string, bigint>();
  for (const c of claims) {
    const month = c.date.slice(0, 7);
    let sum = totals.get(month) ?? 0n;
    if (countsLive(c, heldIds)) {
      const person = people.find((p) => p.id === c.personId);
      sum += dueOfClaim(c, gradeOn(person, c.date)) ?? 0n;
    }
    totals.set(month, sum);
  }
  if (totals.size === 0) return null;
  return (
    <table data-testid="month-totals">
      <thead>
        <tr>
          <th>Month</th>
          <th>Due</th>
        </tr>
      </thead>
      <tbody>
        {[...totals.keys()].sort().map((m) => (
          <tr key={m}>
            <td>{m}</td>
            <td data-testid={`month-${m}-due-total`}><Fig v={money(totals.get(m)!)} /></td>
          </tr>
        ))}
      </tbody>
    </table>
  );
}

export const contribution = SheetView.fill({ order: 21.8, Component: MonthTotals });
