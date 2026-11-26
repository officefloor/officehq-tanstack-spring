import { useFigure } from '../locale/useLocale';
import { SheetBody } from '../../slots/defs/sheetBody';
import { counts, isPendingLate, isReviewLate, useClaims, useTags } from '../claims/useClaims';
import { claimDue } from '../claims/figure';
import { STATUSES, gradeDueTotals, statusCounts } from '../claims/useSheetTotals';
import { gradeOn, useGrades, usePeople } from '../people/usePeople';
import { periodDueHundredths, usePeriods } from '../periods/usePeriods';
import { showHundredths, useRates } from '../rates/useRates';
import { useFloor, useLate, useSettings } from '../settings/useSettings';
import { useSheetToday } from '../sheet/useSheet';
import { isActive } from '../active/active';
import { useVoidReasons } from '../voidReasons/useVoidReasons';


/**
 * The sheet's summary, worked out from the same figures as the lists so it always agrees with them:
 * per grade, the people on it today (retired people left out) and their due-totals added up (an
 * n/a due-total adds nothing) and how many of them are active; per period, its due-total and its
 * change from the period before it by start date (none for the earliest); per status, how many claims have it;
 * per tag ever used on the sheet, the due of the claims that count which carry it (a claim with two tags counts in both);
 * per calendar month (yyyy-mm) any claim on the sheet is dated in, the due of the claims dated in it that count;
 * per void reason on the sheet's list, how many VOID claims were voided with it.
 */
function Summary({ sheetId }: { sheetId: string }) {
  const fig = useFigure();
  const people = usePeople(sheetId).data ?? [];
  const claims = useClaims(sheetId).data ?? [];
  const periods = usePeriods(sheetId).data ?? [];
  const rates = useRates(sheetId).data;
  const today = useSheetToday(sheetId);
  const floor = useFloor(sheetId);
  const late = useLate(sheetId, today);

  const byStatus = statusCounts(claims);
  const reviewSla = useSettings(sheetId).data?.reviewSla;
  const pendingSla = useSettings(sheetId).data?.pendingSla;
  const reviewLateCount = claims.filter((c) => isReviewLate(c, reviewSla, today)).length;
  const pendingLateCount = claims.filter((c) => isPendingLate(c, pendingSla, today)).length;
  const current = people.filter((p) => !p.retired);
  const sheetGrades = useGrades(sheetId);
  const gradeDues = gradeDueTotals(people, claims, rates, today, floor, late, sheetGrades);
  const grades = sheetGrades.map((grade) => {
    const on = current.filter((p) => gradeOn(p, today) === grade);
    const due = gradeDues[grade] ?? 0n;
    const activeCount = on.filter((p) => isActive(p, claims, today)).length;
    return { grade, count: on.length, due, active: activeCount };
  });

  // Each period's due-total, and its change from the one starting before it (the earliest has none).
  const periodTotals = periods.map((p) => ({ period: p, due: periodDueHundredths(p, claims, people, rates, floor, late) }));
  const byStart = [...periodTotals].sort((a, b) => a.period.from.localeCompare(b.period.from));
  const periodChange = new Map<number, bigint | undefined>(
    byStart.map((t, i) => [t.period.id, i === 0 ? undefined : t.due - byStart[i - 1].due]));

  const usedTags = useTags(sheetId).data ?? [];
  const byId = new Map(people.map((p) => [p.id, p]));
  const tags = [...new Set([...usedTags, ...claims.flatMap((c) => c.tags ?? []),
    ...people.flatMap((p) => p.tags ?? [])])].sort();
  const tagTotals = tags.map((tag) => {
    let due = 0n;
    for (const c of claims) {
      const person = byId.get(c.personId);
      // A claim counts (once) when it or its person carries the tag.
      const carries = (c.tags ?? []).includes(tag) || (person?.tags ?? []).includes(tag);
      if (person === undefined || !carries || !counts(c, person, today)) continue;
      due += claimDue(c, person, rates, floor, late) ?? 0n;
    }
    return { tag, due };
  });

  const months = [...new Set(claims.map((c) => c.date.slice(0, 7)))].sort();
  const monthTotals = months.map((month) => {
    let due = 0n;
    for (const c of claims) {
      const person = byId.get(c.personId);
      if (person === undefined || c.date.slice(0, 7) !== month || !counts(c, person, today)) continue;
      due += claimDue(c, person, rates, floor, late) ?? 0n;
    }
    return { month, due };
  });

  const voidReasons = (useVoidReasons(sheetId).data ?? []).map((r) => ({
    reason: r.reason,
    count: claims.filter((c) => c.status === 'VOID' && c.voidReason === r.reason).length,
  }));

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
          {grades.map((g) => (
            <tr key={g.grade}>
              <td>{g.grade}</td>
              <td data-testid={`summary-grade-${g.grade}-count`}>{g.count}</td>
              <td data-testid={`summary-grade-${g.grade}-due-total`}>{fig(showHundredths(g.due))}</td>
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
          {periodTotals.map(({ period: p, due }) => {
            const change = periodChange.get(p.id);
            return (
              <tr key={p.id}>
                <td>{p.name}</td>
                <td data-testid={`summary-period-${p.name}-due-total`}>{fig(showHundredths(due))}</td>
                <td data-testid={`summary-period-${p.name}-change`}>
                  {change === undefined ? '' : fig(showHundredths(change))}
                </td>
              </tr>
            );
          })}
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
              <td data-testid={`summary-status-${s}-count`}>{byStatus[s]}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <p>Review-late claims: <span data-testid="summary-review-late-count">{reviewLateCount}</span></p>
      <p>Pending-late claims: <span data-testid="summary-pending-late-count">{pendingLateCount}</span></p>
      <table data-testid="summary-tags">
        <thead>
          <tr>
            <th>Tag</th>
            <th>Due total</th>
          </tr>
        </thead>
        <tbody>
          {tagTotals.map((t) => (
            <tr key={t.tag}>
              <td>{t.tag}</td>
              <td data-testid={`tag-${t.tag}-due-total`}>{fig(showHundredths(t.due))}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <table data-testid="summary-months">
        <thead>
          <tr>
            <th>Month</th>
            <th>Due total</th>
          </tr>
        </thead>
        <tbody>
          {monthTotals.map((m) => (
            <tr key={m.month}>
              <td>{m.month}</td>
              <td data-testid={`month-${m.month}-due-total`}>{fig(showHundredths(m.due))}</td>
            </tr>
          ))}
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
            <tr key={r.reason}>
              <td>{r.reason}</td>
              <td data-testid={`summary-void-${r.reason}-count`}>{r.count}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 25, Component: Summary });
