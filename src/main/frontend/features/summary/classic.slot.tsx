import { SheetView } from '../../slots/defs/sheetView';
import { countsLive, heldIdsOf, useClaims } from '../claims/useClaims';
import { usePeriods, type Period } from '../periods/usePeriods';
import { gradeOn, usePeople } from '../people/usePeople';
import { useDueTotals } from '../rates/rates.slot';
import { hundredths, money, useClaimDue } from '../rates/useRates';
import { Fig } from '../locale/Fig';

/**
 * A period's classic due-total in hundredths: the figures (as each claim row shows them now) of the
 * claims whose due-by falls in the period, counting each claim by its status now (OPEN, PENDING and
 * SETTLED count, as the live totals count them); n/a ones add nothing. A closed or soft-closed
 * period shows the figure fixed when it closed.
 */
export function useClassicPeriodDueTotal(sheetId: string): (period: Period) => bigint {
  const people = usePeople(sheetId).data ?? [];
  const claims = useClaims(sheetId).data ?? [];
  const dueOfClaim = useClaimDue(sheetId);
  const heldIds = heldIdsOf(people);
  return (period) => {
    if ((period.closed || period.soft) && period.closedTotal !== null) return hundredths(period.closedTotal);
    return claims
      .filter((c) => countsLive(c, heldIds) && period.from <= c.dueBy && c.dueBy <= period.to)
      .reduce((sum, c) => {
        const person = people.find((p) => p.id === c.personId);
        return sum + (dueOfClaim(c, gradeOn(person, c.date)) ?? 0n);
      }, 0n);
  };
}

/** The sheet's classic due-total in hundredths: everyone's due-total added up, with no trimming (n/a ones add nothing). */
export function useClassicDueTotal(sheetId: string): bigint {
  const people = usePeople(sheetId).data ?? [];
  const dueOfPerson = useDueTotals(sheetId);
  return people.reduce((sum, p) => sum + (dueOfPerson(p.id) ?? 0n), 0n);
}

/** The classic summary, shown beside the summary: per period its classic due-total, and the sheet's untrimmed due-total. */
function ClassicSummary({ sheetId }: { sheetId: string }) {
  const periods = usePeriods(sheetId).data ?? [];
  const dueOfPeriod = useClassicPeriodDueTotal(sheetId);
  const total = useClassicDueTotal(sheetId);
  return (
    <section data-testid="classic-summary">
      <h2>Classic summary</h2>
      <table>
        <thead>
          <tr>
            <th>Period</th>
            <th>Due total</th>
          </tr>
        </thead>
        <tbody>
          {periods.map((period) => (
            <tr key={period.id}>
              <td>{period.name}</td>
              <td data-testid={`classic-period-${period.name}-due-total`}><Fig v={money(dueOfPeriod(period))} /></td>
            </tr>
          ))}
        </tbody>
      </table>
      <p>
        Due total: <strong data-testid="classic-due-total"><Fig v={money(total)} /></strong>
      </p>
    </section>
  );
}

export const contribution = SheetView.fill({ order: 26, Component: ClassicSummary });
