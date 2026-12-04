import { SheetView } from '../../slots/defs/sheetView';
import { useIsActive } from '../active/active.slot';
import { isPendingLate, isReviewLate, useClaims } from '../claims/useClaims';
import { useSettings } from '../access/useAccess';
import { useSheetToday } from '../sheet/useSheet';
import { usePeriodDueTotal } from '../periods/periods.slot';
import { Period, usePeriods } from '../periods/usePeriods';
import { usePeople } from '../people/usePeople';
import { useDueTotals } from '../rates/rates.slot';
import { money } from '../rates/useRates';
import { useVoidReasons } from '../voidreasons/useVoidReasons';
import { Fig } from '../locale/Fig';
import { useGradeCodes } from '../grades/useGrades';

/** Every status the summary counts; one no claim has counts 0. */
export const STATUSES: string[] = ['DRAFT', 'OPEN', 'PENDING', 'SETTLED', 'VOID', 'REVIEW'];

/** How many of the sheet's claims have each status. */
export function useStatusCounts(sheetId: string): (status: string) => number {
  const claims = useClaims(sheetId).data ?? [];
  return (status) => claims.filter((c) => c.status === status).length;
}

/**
 * The sheet's summary, worked out from the same figures the lists show. Per grade: how many people
 * are on it today (retired people left out, whether or not they are listed) and their due-totals
 * added up (n/a ones add nothing), and how many of them are active. Per period: its due-total, as its row shows it, and its change from the
 * period before it by start date (none for the earliest). Per status: how
 * many of the sheet's claims have it, and how many REVIEW claims are review-late. Per reason on the sheet's void list: how many VOID claims were voided with it.
 */
function Summary({ sheetId }: { sheetId: string }) {
  const people = usePeople(sheetId).data ?? [];
  const GRADES = useGradeCodes(sheetId);
  const countOf = useStatusCounts(sheetId);
  const periods = usePeriods(sheetId).data ?? [];
  const dueOfPerson = useDueTotals(sheetId);
  const dueOfPeriod = usePeriodDueTotal(sheetId);
  const isActive = useIsActive(sheetId);
  const active = people.filter((p) => !p.retired);
  const claims = useClaims(sheetId).data ?? [];
  const voidReasons = useVoidReasons(sheetId).data ?? [];
  const today = useSheetToday(sheetId);
  const reviewSla = useSettings(sheetId).data?.reviewSla;
  const pendingSla = useSettings(sheetId).data?.pendingSla;
  return (
    <section data-testid="summary">
      <h2>Summary</h2>
      <table>
        <thead>
          <tr>
            <th>Grade</th>
            <th>People</th>
            <th>Due total</th>
            <th>Active</th>
          </tr>
        </thead>
        <tbody>
          {GRADES.map((g) => {
            const onGrade = active.filter((p) => p.grade === g);
            const due = onGrade.reduce((sum, p) => sum + (dueOfPerson(p.id) ?? 0n), 0n);
            return (
              <tr key={g}>
                <td>{g}</td>
                <td data-testid={`summary-grade-${g}-count`}>{onGrade.length}</td>
                <td data-testid={`summary-grade-${g}-due-total`}><Fig v={money(due)} /></td>
                <td data-testid={`summary-grade-${g}-active`}>{onGrade.filter((p) => isActive(p.id)).length}</td>
              </tr>
            );
          })}
        </tbody>
      </table>
      <table>
        <thead>
          <tr>
            <th>Period</th>
            <th>Due total</th>
            <th>Change</th>
          </tr>
        </thead>
        <tbody>
          {periods.map((period) => {
            const previous = periods
              .filter((p) => p.from < period.from)
              .reduce<Period | undefined>((best, p) => (best === undefined || p.from > best.from ? p : best), undefined);
            return (
              <tr key={period.id}>
                <td>{period.name}</td>
                <td data-testid={`summary-period-${period.name}-due-total`}><Fig v={money(dueOfPeriod(period))} /></td>
                <td data-testid={`summary-period-${period.name}-change`}>
                  <Fig v={previous === undefined ? '' : money(dueOfPeriod(period) - dueOfPeriod(previous))} />
                </td>
              </tr>
            );
          })}
        </tbody>
      </table>
      <table>
        <thead>
          <tr>
            <th>Status</th>
            <th>Claims</th>
          </tr>
        </thead>
        <tbody>
          {STATUSES.map((s) => (
            <tr key={s}>
              <td>{s}</td>
              <td data-testid={`summary-status-${s}-count`}>{countOf(s)}</td>
            </tr>
          ))}
          <tr>
            <td>REVIEW late</td>
            <td data-testid="summary-review-late-count">{claims.filter((c) => isReviewLate(c, today, reviewSla)).length}</td>
          </tr>
          <tr>
            <td>PENDING late</td>
            <td data-testid="summary-pending-late-count">{claims.filter((c) => isPendingLate(c, today, pendingSla)).length}</td>
          </tr>
        </tbody>
      </table>
      <table>
        <thead>
          <tr>
            <th>Void reason</th>
            <th>Voided claims</th>
          </tr>
        </thead>
        <tbody>
          {voidReasons.map(({ reason }) => (
            <tr key={reason}>
              <td>{reason}</td>
              <td data-testid={`summary-void-${reason}-count`}>
                {claims.filter((c) => c.status === 'VOID' && c.voidReason === reason).length}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

export const contribution = SheetView.fill({ order: 25, Component: Summary });
