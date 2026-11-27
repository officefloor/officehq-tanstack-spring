import { SheetBody } from '../../slots/defs/sheetBody';
import { GRADES, usePeople } from '../people/usePeople';
import { isReviewLate, useClaims } from '../claims/useClaims';
import { format, hundredths, personDueTotal, sumSkippingNa, useLate, useRates } from '../rates/useRates';
import { useSettings } from '../access/useAccess';
import { useSheetToday } from '../sheet/useSheet';
import { classicPeriodDueTotal, periodDueTotal, usePeriods } from '../periods/usePeriods';
import { isActive } from '../people/active.slot';
import { useVoidReasons } from '../voidReasons/useVoidReasons';

/** Every claim status the summary counts, in the order it shows them. */
export const STATUSES = ['DRAFT', 'OPEN', 'PENDING', 'SETTLED', 'VOID', 'REVIEW'] as const;

/** How many of the sheet's claims have each status, in the order of STATUSES. */
export function useStatusCounts(sheetId: string): { status: (typeof STATUSES)[number]; count: number }[] {
  const all = useClaims(sheetId).data ?? [];
  return STATUSES.map((s) => ({ status: s, count: all.filter((c) => c.status === s).length }));
}

// The sheet at a glance, worked out with the very functions the lists use so every figure agrees
// with them. Per grade: the people on it today (retired people left out) and their due-totals
// added up (skipping n/a), and how many of them are active. Per period: its due-total and its change from the period before it. Per status: how many claims have it.
// Per void reason on the list: how many VOID claims were voided with it. And how many REVIEW claims are late for review.
function Summary({ sheetId }: { sheetId: string; user: string }) {
  const people = usePeople(sheetId);
  const claims = useClaims(sheetId);
  const rates = useRates(sheetId);
  const periods = usePeriods(sheetId);
  const today = useSheetToday(sheetId);
  const floor = useSettings(sheetId).data?.floor;
  const cap = useSettings(sheetId).data?.cap;
  const late = useLate(sheetId);
  const allClaims = claims.data ?? [];
  const statusCounts = useStatusCounts(sheetId);
  const voidReasons = useVoidReasons(sheetId).data ?? [];
  const reviewSla = useSettings(sheetId).data?.reviewSla;
  const reviewLate = allClaims.filter((c) => isReviewLate(c, reviewSla, today)).length;

  const current = (people.data ?? []).filter((p) => !p.retired);
  const grades = GRADES.map((g) => {
    const onGrade = current.filter((p) => p.grade === g);
    const total = sumSkippingNa(
      onGrade.map((p) => personDueTotal(p, allClaims.filter((c) => c.personId === p.id), rates.data, today, floor, late, cap)),
    );
    const active = onGrade.filter((p) => isActive(p, allClaims.filter((c) => c.personId === p.id), today)).length;
    return { grade: g, count: onGrade.length, total, active };
  });

  // Each period's due-total, and its change from the period before it by from-date (none for the earliest).
  const periodRows = (periods.data ?? []).map((p) => ({
    period: p,
    total: periodDueTotal(p, people.data, claims.data, rates.data, floor, late),
  }));
  const byStart = [...periodRows].sort((a, b) => (a.period.from < b.period.from ? -1 : a.period.from > b.period.from ? 1 : 0));
  const changes = new Map<number, string>();
  byStart.forEach((r, i) => {
    changes.set(r.period.id, i === 0 ? '' : format(hundredths(r.total) - hundredths(byStart[i - 1].total)));
  });

  return (
    <section data-testid="summary-panel">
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
          {grades.map((g) => (
            <tr key={g.grade} data-testid={`summary-grade-${g.grade}`}>
              <td>{g.grade}</td>
              <td data-testid={`summary-grade-${g.grade}-count`}>{g.count}</td>
              <td data-testid={`summary-grade-${g.grade}-due-total`}>{g.total}</td>
              <td data-testid={`summary-grade-${g.grade}-active`}>{g.active}</td>
            </tr>
          ))}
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
          {periodRows.map(({ period: p, total }) => (
            <tr key={p.id} data-testid={`summary-period-${p.name}`}>
              <td>{p.name}</td>
              <td data-testid={`summary-period-${p.name}-due-total`}>
                {total}
              </td>
              <td data-testid={`summary-period-${p.name}-change`}>{changes.get(p.id)}</td>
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
          {statusCounts.map(({ status: s, count }) => (
            <tr key={s} data-testid={`summary-status-${s}`}>
              <td>{s}</td>
              <td data-testid={`summary-status-${s}-count`}>{count}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <p>
        Late for review: <strong data-testid="summary-review-late-count">{reviewLate}</strong>
      </p>
      <table data-testid="summary-void-reasons">
        <thead>
          <tr>
            <th>Void reason</th>
            <th>Voided claims</th>
          </tr>
        </thead>
        <tbody>
          {voidReasons.map((v) => (
            <tr key={v.id} data-testid={`summary-void-${v.reason}`}>
              <td>{v.reason}</td>
              <td data-testid={`summary-void-${v.reason}-count`}>
                {allClaims.filter((c) => c.status === 'VOID' && c.voidReason === v.reason).length}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

// The classic summary, shown beside the summary. Per period: its due-total counting each claim by its status now
// (OPEN, PENDING and SETTLED count; a closed period shows the figure fixed when it closed). And the sheet's
// due-total with no trimming: everyone's (capped) due-total added up, skipping n/a.
function ClassicSummary({ sheetId }: { sheetId: string; user: string }) {
  const people = usePeople(sheetId);
  const claims = useClaims(sheetId);
  const rates = useRates(sheetId);
  const periods = usePeriods(sheetId);
  const today = useSheetToday(sheetId);
  const floor = useSettings(sheetId).data?.floor;
  const cap = useSettings(sheetId).data?.cap;
  const late = useLate(sheetId);
  const allClaims = claims.data ?? [];

  const dueTotal = sumSkippingNa(
    (people.data ?? []).map((p) =>
      personDueTotal(p, allClaims.filter((c) => c.personId === p.id), rates.data, today, floor, late, cap),
    ),
  );

  return (
    <section data-testid="classic-summary-panel">
      <h2>Classic summary</h2>
      <p>
        Due total: <strong data-testid="classic-due-total">{dueTotal}</strong>
      </p>
      <table data-testid="classic-periods">
        <thead>
          <tr>
            <th>Period</th>
            <th>Due total</th>
          </tr>
        </thead>
        <tbody>
          {(periods.data ?? []).map((p) => (
            <tr key={p.id} data-testid={`classic-period-${p.name}`}>
              <td>{p.name}</td>
              <td data-testid={`classic-period-${p.name}-due-total`}>
                {classicPeriodDueTotal(p, people.data, claims.data, rates.data, floor, late)}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

export const contributions = [
  SheetBody.fill({ order: 30, Component: Summary }),
  SheetBody.fill({ order: 31, Component: ClassicSummary }),
];
