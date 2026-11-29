import { HomePage } from '../../slots/defs/homePage';
import { isActive } from '../active/active';
import { useClaims, useVoidReasons } from '../claims/claims';
import { useGrades, gradeOn, isRetired, usePeople } from '../people/people';
import { periodDueTotal, usePeriods } from '../periods/periods';
import { format, hundredths, useRates } from '../rates/rates';
import { personDue, useDueCap } from '../rates/due.slot';
import { isPendingLate, isReviewLate, useFloor, useLate, usePendingSla, useReviewSla } from '../settings/settings';
import { useSheetToday } from '../sheet/today';
import { useFigures } from '../locale/locale';

/** The statuses the summary counts claims by. */
export const STATUSES = ['DRAFT', 'OPEN', 'PENDING', 'SETTLED', 'VOID', 'REVIEW'] as const;

// The sheet's summary, worked from the same figures the lists show: per grade, the people on it on the sheet's today
// (retired people left out), their due-totals added up (an n/a one adding nothing) and how many of them are active; per period, its due-total and its change from the period before it by from-date; per
// status, how many claims have it; per void reason on the sheet's list, how many VOID claims were voided with it.
function Summary({ sheet }: { sheet: string }) {
  const grades = useGrades(sheet);
  const fig = useFigures();
  const people = usePeople(sheet);
  const claims = useClaims(sheet);
  const periods = usePeriods(sheet);
  const rates = useRates(sheet).data;
  const today = useSheetToday(sheet);
  const floor = useFloor(sheet);
  const late = useLate(sheet);
  const cap = useDueCap(sheet);
  const reviewSla = useReviewSla(sheet);
  const pendingSla = usePendingSla(sheet);
  const voidReasons = useVoidReasons(sheet).data ?? [];
  const allClaims = claims.data ?? [];
  const unretired = (people.data ?? []).filter((p) => !isRetired(p));
  // Each period's due-total, and its change from the period before it by from-date (none for the earliest).
  const periodRows = (periods.data ?? []).map((p) => ({
    p,
    total: periodDueTotal(p, allClaims, people.data, rates, floor, late),
  }));
  const byFrom = [...periodRows].sort((a, b) => (a.p.from < b.p.from ? -1 : a.p.from > b.p.from ? 1 : 0));
  const changeOf = new Map<number, string>();
  byFrom.forEach((r, i) => {
    changeOf.set(r.p.id, i === 0 ? '' : format(hundredths(r.total) - hundredths(byFrom[i - 1].total)));
  });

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
          {grades.map((g) => {
            const onGrade = unretired.filter((p) => (today === undefined ? p.grade : gradeOn(p, today)) === g);
            const due = onGrade.reduce(
              (s, p) => s + (personDue(p, allClaims, rates, today, floor, late, cap, people.data) ?? 0n),
              0n,
            );
            return (
              <tr key={g}>
                <td>{g}</td>
                <td data-testid={`summary-grade-${g}-count`}>{onGrade.length}</td>
                <td data-testid={`summary-grade-${g}-due-total`}>{fig(format(due))}</td>
                <td data-testid={`summary-grade-${g}-active`}>
                  {onGrade.filter((p) => isActive(p, allClaims, today)).length}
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
          {periodRows.map(({ p, total }) => (
            <tr key={p.id}>
              <td>{p.name}</td>
              <td data-testid={`summary-period-${p.name}-due-total`}>{fig(total)}</td>
              <td data-testid={`summary-period-${p.name}-change`}>{fig(changeOf.get(p.id))}</td>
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
            <tr key={s}>
              <td>{s}</td>
              <td data-testid={`summary-status-${s}-count`}>{allClaims.filter((c) => c.status === s).length}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <p>
        Late in review:{' '}
        <span data-testid="summary-review-late-count">
          {allClaims.filter((c) => isReviewLate(c, reviewSla, today)).length}
        </span>
      </p>
      <p>
        Late pending approval:{' '}
        <span data-testid="summary-pending-late-count">
          {allClaims.filter((c) => isPendingLate(c, pendingSla, today)).length}
        </span>
      </p>
      <table data-testid="summary-void-reasons">
        <thead>
          <tr>
            <th>Void reason</th>
            <th>Claims</th>
          </tr>
        </thead>
        <tbody>
          {voidReasons.map((r) => (
            <tr key={r}>
              <td>{r}</td>
              <td data-testid={`summary-void-${r}-count`}>
                {allClaims.filter((c) => c.status === 'VOID' && c.voidReason === r).length}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

export const contribution = HomePage.fill({ order: 40, Component: Summary });
