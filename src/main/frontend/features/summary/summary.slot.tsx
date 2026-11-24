import { useGradeCodes } from '../grades/grades';
import { SheetMain } from '../../slots/defs/sheetMain';
import { isActive } from '../active/active';
import { useClaims } from '../claims/claims';
import { gradeOn, usePeople } from '../people/people';
import { usePeriods } from '../periods/periods';
import { periodDue } from '../periods/periods.slot';
import { hundredths, showHundredths, useCap, useFloor, useRateOn } from '../rates/rates';
import { personDue } from '../rates/rates.slot';
import { useSheetToday } from '../sheet/sheetToday';
import { useLate } from '../terms/terms';
import { useVoidReasons } from '../voidreasons/voidReasons';
import { isReviewLate, useReviewSla } from '../reviewsla/reviewSla';
import { isPendingLate, usePendingSla } from '../pendingsla/pendingSla';

/** Every claim status the summary counts, in order. */
export const STATUSES = ['DRAFT', 'OPEN', 'PENDING', 'SETTLED', 'VOID', 'REVIEW'] as const;

/** How many of the sheet's claims are in the given status, as the summary counts them. */
export function statusCount(claims: readonly { status: string }[], status: string): number {
  return claims.filter((c) => c.status === status).length;
}

/**
 * The sheet's summary, computed from the same figures the lists show: per grade, the people on it
 * today (retired people left out), their due-totals added up (n/a adds nothing) and how many of
 * them are active; per period, its
 * due-total as the period list shows it and its change from the period starting before it; per status, the count of the sheet's claims in it; per
 * reason on the sheet's list of void reasons, the count of VOID claims voided with it.
 */
function Summary({ sheetId, user }: { sheetId: string; user: string }) {
  const gradeCodes = useGradeCodes(sheetId);
  const people = usePeople(sheetId).data ?? [];
  const claims = useClaims(sheetId).data ?? [];
  const periods = usePeriods(sheetId).data ?? [];
  const rate = useRateOn(sheetId);
  const today = useSheetToday(sheetId, user);
  const floor = useFloor(sheetId);
  const late = useLate(sheetId, user);
  const cap = useCap(sheetId);
  const voidReasons = useVoidReasons(sheetId).data ?? [];
  const reviewSla = useReviewSla(sheetId);
  const pendingSla = usePendingSla(sheetId);

  const active = people.filter((p) => !p.retired);
  // Each period's due-total in hundredths, and its change from the period starting just before it.
  const periodTotal = (p: (typeof periods)[number]) =>
    p.closedTotal != null ? hundredths(p.closedTotal) : periodDue(p, claims, people, rate, floor, late);
  const byStart = [...periods].sort((a, b) => (a.from < b.from ? -1 : a.from > b.from ? 1 : a.id - b.id));
  const periodChange = new Map<number, string>();
  byStart.forEach((p, i) => {
    periodChange.set(p.id, i === 0 ? '' : showHundredths(periodTotal(p) - periodTotal(byStart[i - 1])));
  });
  const gradeToday = (p: (typeof people)[number]) => (today ? gradeOn(p, today) : p.grade);

  return (
    <section data-testid="summary">
      <h2>Summary</h2>
      <table data-testid="summary-grades">
        <thead>
          <tr>
            <th>Grade</th>
            <th>People</th>
            <th>Due total</th>
            <th>Active</th>
          </tr>
        </thead>
        <tbody>
          {gradeCodes.map((g) => {
            const onGrade = active.filter((p) => gradeToday(p) === g);
            const total = onGrade.reduce((acc, p) => acc + (personDue(p, claims, rate, today, floor, late, cap, people) ?? 0n), 0n);
            return (
              <tr key={g} data-testid={`summary-grade-${g}`}>
                <td>{g}</td>
                <td data-testid={`summary-grade-${g}-count`}>{onGrade.length}</td>
                <td data-testid={`summary-grade-${g}-due-total`}>{showHundredths(total)}</td>
                <td data-testid={`summary-grade-${g}-active`}>
                  {onGrade.filter((p) => isActive(p, claims, today)).length}
                </td>
              </tr>
            );
          })}
        </tbody>
      </table>
      <table data-testid="summary-periods">
        <thead>
          <tr>
            <th>Period</th>
            <th>Due total</th>
            <th>Change</th>
          </tr>
        </thead>
        <tbody>
          {periods.map((p) => (
            <tr key={p.id} data-testid={`summary-period-${p.name}`}>
              <td>{p.name}</td>
              <td data-testid={`summary-period-${p.name}-due-total`}>
                {p.closedTotal ?? showHundredths(periodDue(p, claims, people, rate, floor, late))}
              </td>
              <td data-testid={`summary-period-${p.name}-change`}>{periodChange.get(p.id)}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <table data-testid="summary-statuses">
        <thead>
          <tr>
            <th>Status</th>
            <th>Claims</th>
          </tr>
        </thead>
        <tbody>
          {STATUSES.map((s) => (
            <tr key={s} data-testid={`summary-status-${s}`}>
              <td>{s}</td>
              <td data-testid={`summary-status-${s}-count`}>{statusCount(claims, s)}</td>
            </tr>
          ))}
          <tr data-testid="summary-review-late">
            <td>REVIEW late</td>
            <td data-testid="summary-review-late-count">
              {claims.filter((c) => isReviewLate(c, reviewSla, today)).length}
            </td>
          </tr>
          <tr data-testid="summary-pending-late">
            <td>PENDING late</td>
            <td data-testid="summary-pending-late-count">
              {claims.filter((c) => isPendingLate(c, pendingSla, today)).length}
            </td>
          </tr>
        </tbody>
      </table>
      <table data-testid="summary-void-reasons">
        <thead>
          <tr>
            <th>Void reason</th>
            <th>Claims</th>
          </tr>
        </thead>
        <tbody>
          {voidReasons.map((r) => (
            <tr key={r.reason} data-testid={`summary-void-${r.reason}`}>
              <td>{r.reason}</td>
              <td data-testid={`summary-void-${r.reason}-count`}>
                {claims.filter((c) => c.status === 'VOID' && c.voidReason === r.reason).length}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

export const contribution = SheetMain.fill({ order: 26, Component: Summary });
