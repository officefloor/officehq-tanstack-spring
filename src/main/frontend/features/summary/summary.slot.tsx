import { isActive } from '../active/active';
import { HomeMain } from '../../slots/defs/homeMain';
import { formatCents, toCents, useClaims } from '../claims/claimsQuery';
import type { Claim } from '../claims/claimsQuery';
import { GRADES, gradeOn, usePeople } from '../people/peopleQuery';
import type { Person } from '../people/peopleQuery';
import type { Rate } from '../rates/ratesQuery';
import type { Late } from '../claims/overdue';
import { classicPeriodDueTotal, periodDueTotal } from '../periods/periodDueTotal';
import { usePeriods } from '../periods/periodsQuery';
import { dueTotal } from '../rates/dueTotal';
import { NA, useRates } from '../rates/ratesQuery';
import { useCurrentUser, useSheetId } from '../session/session';
import { useFloor, useLate, usePendingSla, useReviewSla } from '../settings/settingsQuery';
import { reviewLateCount } from '../claims/reviewLate';
import { pendingLateCount } from '../claims/pendingLate';
import { useSheet } from '../sheet/sheetQuery';
import { useVoidReasons } from '../voidReasons/voidReasonsQuery';
import { useSheetGrades } from '../grades/gradesQuery';

/** Every status the summary counts, in the order shown. */
export const STATUSES = ['DRAFT', 'OPEN', 'PENDING', 'SETTLED', 'VOID', 'REVIEW'] as const;

/** How many of the claims are in a status. */
export function statusCount(claims: Claim[], status: string): number {
  return claims.filter((c) => c.status === status).length;
}

/** How many VOID claims were voided with a reason. */
export function voidReasonCount(claims: Claim[], reason: string): number {
  return claims.filter((c) => c.status === 'VOID' && c.voidReason === reason).length;
}

/** The due-totals, in cents, of the people on a grade today (retired people left out), added up skipping n/a. */
export function gradeDueCents(people: Person[], claims: Claim[], rates: Rate[], today: string, floor: string, late: Late, g: string): number {
  let cents = 0;
  for (const p of people) {
    if (p.retired || gradeOn(p, today) !== g) continue;
    const d = dueTotal(p, claims, rates, today, floor, late, people);
    if (d !== NA) cents += toCents(d);
  }
  return cents;
}

// The summary panel: per grade, the people on it today (retired people left out) and their
// due-totals added up (skipping n/a) and how many of them are active; per period, its due-total and its
// change from the period before it by start date (blank for the earliest); per status, the claims in it.
// Each figure is worked out by the same functions as the list, so they always agree.
function Summary() {
  const grades = useSheetGrades();
  const [user] = useCurrentUser();
  const [sheetId] = useSheetId();
  const sheet = useSheet(sheetId, user);
  const people = usePeople(sheetId, user, sheet.isSuccess);
  const claims = useClaims(sheetId, user, sheet.isSuccess);
  const rates = useRates(sheetId, user, sheet.isSuccess);
  const periods = usePeriods(sheetId, user, sheet.isSuccess);
  const floor = useFloor(sheetId, user, sheet.isSuccess);
  const late = useLate(sheetId, user, sheet.isSuccess);
  const reviewSla = useReviewSla(sheetId, user, sheet.isSuccess);
  const pendingSla = usePendingSla(sheetId, user, sheet.isSuccess);
  const voidReasons = useVoidReasons(sheetId, user, sheet.isSuccess);

  if (!user || !sheet.data) return null;
  const today = sheet.data.today ?? '';
  const ready = people.data && claims.data && rates.data && today && floor && late;

  const grade = (g: string) => {
    if (!ready) return { count: '', due: '', active: '' };
    let count = 0;
    let active = 0;
    for (const p of people.data!) {
      if (p.retired || gradeOn(p, today) !== g) continue;
      count += 1;
      if (isActive(p, claims.data!, today)) active += 1;
    }
    const cents = gradeDueCents(people.data!, claims.data!, rates.data!, today, floor!, late!, g);
    return { count: String(count), due: formatCents(cents), active: String(active) };
  };

  // Each period's due-total ('' while not yet known), and its change from the period before it by
  // from-date (ties kept in id order): this total minus that one's; '' for the earliest or when either is unknown.
  const periodList = periods.data ?? [];
  const periodTotal = new Map<number, string>();
  for (const p of periodList) {
    periodTotal.set(p.id, ready || p.closed ? periodDueTotal(p, people.data ?? [], claims.data ?? [], rates.data ?? [], floor ?? '0.00', late ?? { today: '', terms: 0, latePct: '0.00' }) : '');
  }
  const periodChange = new Map<number, string>();
  const byStart = [...periodList].sort((a, b) => (a.from < b.from ? -1 : a.from > b.from ? 1 : a.id - b.id));
  byStart.forEach((p, i) => {
    const prev = i > 0 ? periodTotal.get(byStart[i - 1].id) ?? '' : '';
    const cur = periodTotal.get(p.id) ?? '';
    periodChange.set(p.id, prev && cur ? formatCents(toCents(cur) - toCents(prev)) : '');
  });

  // The classic summary: per period, its due-total counting each claim by its status now (a closed
  // period keeps the figure fixed when closed); and the sheet's due-total untrimmed (everyone's
  // due-total added up, skipping n/a).
  const lateOr = late ?? { today: '', terms: 0, latePct: '0.00' };
  const classicPeriod = (p: (typeof periodList)[number]) =>
    ready || p.closed ? classicPeriodDueTotal(p, people.data ?? [], claims.data ?? [], rates.data ?? [], floor ?? '0.00', lateOr) : '';
  let classicTotal = '';
  if (ready) {
    let cents = 0;
    for (const p of people.data!) {
      const d = dueTotal(p, claims.data!, rates.data!, today, floor!, late!, people.data!);
      if (d !== NA) cents += toCents(d);
    }
    classicTotal = formatCents(cents);
  }

  return (
    <>
    <section data-testid="summary">
      <h2>Summary</h2>
      <table>
        <thead>
          <tr><th>Grade</th><th>People</th><th>Due total</th><th>Active</th></tr>
        </thead>
        <tbody>
          {grades.map((g) => {
            const f = grade(g);
            return (
              <tr key={g} data-testid={`summary-grade-${g}`}>
                <td>{g}</td>
                <td data-testid={`summary-grade-${g}-count`}>{f.count}</td>
                <td data-testid={`summary-grade-${g}-due-total`}>{f.due}</td>
                <td data-testid={`summary-grade-${g}-active`}>{f.active}</td>
              </tr>
            );
          })}
        </tbody>
      </table>
      <table>
        <thead>
          <tr><th>Period</th><th>Due total</th><th>Change</th></tr>
        </thead>
        <tbody>
          {periodList.map((p) => (
            <tr key={p.id} data-testid={`summary-period-${p.name}`}>
              <td>{p.name}</td>
              <td data-testid={`summary-period-${p.name}-due-total`}>{periodTotal.get(p.id)}</td>
              <td data-testid={`summary-period-${p.name}-change`}>{periodChange.get(p.id)}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <table>
        <thead>
          <tr><th>Status</th><th>Claims</th></tr>
        </thead>
        <tbody>
          {STATUSES.map((s) => (
            <tr key={s} data-testid={`summary-status-${s}`}>
              <td>{s}</td>
              <td data-testid={`summary-status-${s}-count`}>
                {claims.data ? String(statusCount(claims.data, s)) : ''}
              </td>
            </tr>
          ))}
          <tr data-testid="summary-review-late">
            <td>Late for review</td>
            <td data-testid="summary-review-late-count">
              {claims.data && today && reviewSla !== undefined ? String(reviewLateCount(claims.data, today, reviewSla)) : ''}
            </td>
          </tr>
          <tr data-testid="summary-pending-late">
            <td>Pending late</td>
            <td data-testid="summary-pending-late-count">
              {claims.data && today && pendingSla !== undefined ? String(pendingLateCount(claims.data, today, pendingSla)) : ''}
            </td>
          </tr>
        </tbody>
      </table>
      <table>
        <thead>
          <tr><th>Void reason</th><th>Voided</th></tr>
        </thead>
        <tbody>
          {(voidReasons.data ?? []).map((v) => (
            <tr key={v.id} data-testid={`summary-void-${v.reason}`}>
              <td>{v.reason}</td>
              <td data-testid={`summary-void-${v.reason}-count`}>
                {claims.data ? String(voidReasonCount(claims.data, v.reason)) : ''}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
    <section data-testid="classic-summary">
      <h2>Classic summary</h2>
      <table>
        <thead>
          <tr><th>Period</th><th>Due total</th></tr>
        </thead>
        <tbody>
          {periodList.map((p) => (
            <tr key={p.id} data-testid={`classic-period-${p.name}`}>
              <td>{p.name}</td>
              <td data-testid={`classic-period-${p.name}-due-total`}>{classicPeriod(p)}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <p>
        Due total: <strong data-testid="classic-due-total">{classicTotal}</strong>
      </p>
    </section>
    </>
  );
}

export const contribution = HomeMain.fill({ order: 30, Component: Summary });
