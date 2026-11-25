import { Fig } from '../locale/locale';
import { HomeMain } from '../../slots/defs/homeMain';
import { gradeOn, isActive, liveClaims, usePeople } from '../people/people';
import { fromCents, useRates } from '../rates/rates';
import { useSheetToday } from '../sheet/sheet';
import { useCapCents, useFloorCents, useLateTerms, useSettings } from '../settings/settings';
import { cappedCents, isPendingLate, isReviewLate, personDueCents, shareMovesOf, useClaims } from '../claims/claims';
import { STATUSES, statusCounts } from '../claims/totals';
import { useVoidReasons } from '../voidreasons/voidreasons';
import { personCutCents, usePools } from '../pools/pools';
import { classicPeriodDueCents, periodDueCents, usePeriods } from '../periods/periods';
import { useSheetGrades } from '../grades/grades';

// The sheet's summary, computed from the same figures as the lists so it always agrees with them:
// per grade, the people on it on the sheet's today (retired people left out) and their due-totals
// added up (a due-total of n/a skipped); per period, its due-total as the period list shows it and
// its change from the period before it by start date; per
// status, how many of the sheet's claims have it; per void reason on the list, how many VOID claims
// were voided with it.
function Summary({ sheetId }: { sheetId: string }) {
  const sheetGrades = useSheetGrades(sheetId);
  const people = usePeople(sheetId).data ?? [];
  const allClaims = useClaims(sheetId).data ?? [];
  const periods = usePeriods(sheetId).data ?? [];
  const rates = useRates(sheetId).data;
  const floor = useFloorCents(sheetId);
  const today = useSheetToday();
  const lateTerms = useLateTerms(sheetId);
  const cap = useCapCents(sheetId);
  const pools = usePools(sheetId).data ?? [];
  const reviewSla = useSettings(sheetId).data?.reviewSla;
  const pendingSla = useSettings(sheetId).data?.pendingSla;

  const voidReasons = useVoidReasons(sheetId).data ?? [];
  const byStatus = statusCounts(allClaims);
  const byGrade = new Map<string, { count: number; cents: bigint; active: number }>(sheetGrades.map((g) => [g, { count: 0, cents: 0n, active: 0 }]));
  const moves = shareMovesOf(liveClaims(allClaims, people, today), people, rates, floor, lateTerms);
  for (const p of people) {
    if (p.retired) continue;
    const grade = today !== '' ? gradeOn(p.grades, today) : p.grade;
    const entry = byGrade.get(grade);
    if (entry === undefined) continue;
    const live = liveClaims(allClaims.filter((c) => c.personId === p.id), [p], today);
    entry.count += 1;
    if (isActive(p, allClaims, today)) entry.active += 1;
    entry.cents += cappedCents(personDueCents(live, rates, p.grades, today, floor, lateTerms, moves.get(p.id)), cap, personCutCents(pools, p.id), live) ?? 0n;
  }

  // Each period's due-total, and its change from the period before it by start date (ties kept in
  // id order); the earliest period has no change.
  const periodCents = new Map(periods.map((p) => [p.id, periodDueCents(p, allClaims, people, rates, floor, lateTerms, today)]));
  const byStart = [...periods].sort((a, b) => (a.from < b.from ? -1 : a.from > b.from ? 1 : a.id - b.id));
  const periodChange = new Map<number, string>();
  byStart.forEach((p, i) => {
    periodChange.set(p.id, i === 0 ? '' : fromCents(periodCents.get(p.id)! - periodCents.get(byStart[i - 1].id)!));
  });

  // The classic summary: per period, its due-total counting each claim by its status now; and the
  // sheet's due-total untrimmed (everyone's capped due-total added up, n/a skipped).
  const classicPeriodCents = new Map(periods.map((p) => [p.id, classicPeriodDueCents(p, allClaims, people, rates, floor, lateTerms, today)]));
  const liveAll = liveClaims(allClaims, people, today);
  const classicDueCents = people.reduce((sum, p) => {
    const own = liveAll.filter((c) => c.personId === p.id);
    return sum + (cappedCents(personDueCents(own, rates, p.grades, today, floor, lateTerms, moves.get(p.id)), cap, personCutCents(pools, p.id), own) ?? 0n);
  }, 0n);

  return (
    <>
    <section data-testid="summary">
      <h2>Summary</h2>
      <table data-testid="summary-grades">
        <thead>
          <tr><th>Grade</th><th>People</th><th>Due total</th><th>Active</th></tr>
        </thead>
        <tbody>
          {sheetGrades.map((g) => (
            <tr key={g}>
              <td>{g}</td>
              <td data-testid={`summary-grade-${g}-count`}>{byGrade.get(g)!.count}</td>
              <td data-testid={`summary-grade-${g}-due-total`}><Fig v={fromCents(byGrade.get(g)!.cents)} /></td>
              <td data-testid={`summary-grade-${g}-active`}>{byGrade.get(g)!.active}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <table data-testid="summary-periods">
        <thead>
          <tr><th>Period</th><th>Due total</th><th>Change</th></tr>
        </thead>
        <tbody>
          {periods.map((p) => (
            <tr key={p.id}>
              <td>{p.name}</td>
              <td data-testid={`summary-period-${p.name}-due-total`}>
                <Fig v={fromCents(periodCents.get(p.id)!)} />
              </td>
              <td data-testid={`summary-period-${p.name}-change`}>{periodChange.get(p.id)}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <table data-testid="summary-statuses">
        <thead>
          <tr><th>Status</th><th>Claims</th></tr>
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
      <p>Late reviews: <span data-testid="summary-review-late-count">{allClaims.filter((c) => isReviewLate(c, reviewSla, today)).length}</span></p>
      <p>Late pendings: <span data-testid="summary-pending-late-count">{allClaims.filter((c) => isPendingLate(c, pendingSla, today)).length}</span></p>
      <table data-testid="summary-void-reasons">
        <thead>
          <tr><th>Void reason</th><th>Voided claims</th></tr>
        </thead>
        <tbody>
          {voidReasons.map((r) => (
            <tr key={r.id}>
              <td>{r.reason}</td>
              <td data-testid={`summary-void-${r.reason}-count`}>
                {allClaims.filter((c) => c.status === 'VOID' && c.voidReason === r.reason).length}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
    <section data-testid="classic-summary">
      <h2>Classic summary</h2>
      <table data-testid="classic-periods">
        <thead>
          <tr><th>Period</th><th>Due total</th></tr>
        </thead>
        <tbody>
          {periods.map((p) => (
            <tr key={p.id}>
              <td>{p.name}</td>
              <td data-testid={`classic-period-${p.name}-due-total`}><Fig v={fromCents(classicPeriodCents.get(p.id)!)} /></td>
            </tr>
          ))}
        </tbody>
      </table>
      <p>Sheet due total: <span data-testid="classic-due-total"><Fig v={fromCents(classicDueCents)} /></span></p>
    </section>
    </>
  );
}

export const contribution = HomeMain.fill({ order: 25, Component: Summary });
