import { HomeMain } from '../../slots/defs/homeMain';
import { useGrades, gradeOn, usePeople } from '../people/people';
import type { Person } from '../people/people';
import type { Claim } from '../claims/claims';
import type { Rate } from '../rates/rates';
import type { Late } from '../sheet/sheet';
import { heldIds, isActive, isReviewLate, isPendingLate, useClaims } from '../claims/claims';
import { difference, sumKnown, useRateByGrade, useRates } from '../rates/rates';
import { personDueTotal, sheetDueTotalClassicOf } from '../rates/rates.slot';
import { periodDueTotal, periodDueTotalClassic } from '../periods/periods.slot';
import { usePeriods } from '../periods/periods';
import { useVoidReasons } from '../voidReasons/voidReasons';
import { useSheetFloor, useSheetInfo, useSheetLate, useSheetToday } from '../sheet/sheet';
import { useFig } from '../locale/locale';

// The sheet's summary, computed from the very figures the lists show so every figure agrees with
// them: per grade, the people on it today (retired people excluded), their due-totals added up
// (an n/a adds nothing) and how many of them are active; per period, its due-total as the periods
// list shows it, and its change from the period before it by start date (its due-total less that
// one's; the earliest period shows nothing); per status, how many of the sheet's claims have it; per reason on the sheet's list
// of void reasons, how many VOID claims were voided with it.

/**
 * A grade's summary due-total: the due-totals of the people on it on the sheet's today (retired
 * people excluded) added up (an n/a adds nothing); 0.00 when no one is on it.
 */
export function gradeDueTotal(grade: string, people: Person[], claims: Claim[], rates: Rate[], byGrade: Map<string, string>, floor: string, late: Late): string {
  const onGrade = people.filter((p) => !p.retired && gradeOn(p, late.today) === grade);
  return sumKnown(onGrade.map((p) => personDueTotal(p, claims, rates, byGrade, floor, late)));
}

export const STATUSES = ['DRAFT', 'OPEN', 'PENDING', 'SETTLED', 'VOID', 'REVIEW'] as const;

function Summary() {
  const grades = useGrades();
  const fig = useFig();
  const people = usePeople();
  const claims = useClaims();
  const rates = useRates();
  const periods = usePeriods();
  const voidReasons = useVoidReasons();
  const byGrade = useRateByGrade();
  const today = useSheetToday();
  const floor = useSheetFloor();
  const late = useSheetLate();
  const reviewSla = useSheetInfo().data?.reviewSla;
  const pendingSla = useSheetInfo().data?.pendingSla;
  const ready =
    people.isSuccess && claims.isSuccess && rates.isSuccess && periods.isSuccess && today !== '' && floor !== '' && late !== undefined;
  if (!ready) return <section data-testid="summary" />;

  const active = people.data.filter((p) => !p.retired);
  const periodDue = new Map(
    periods.data.map((p) => [p.id, periodDueTotal(p, people.data, claims.data, rates.data, byGrade, floor, late)]),
  );
  const byStart = [...periods.data].sort((a, b) => a.from.localeCompare(b.from) || a.id - b.id);
  const periodChange = new Map(
    byStart.map((p, i) => [p.id, i === 0 ? '' : difference(periodDue.get(p.id)!, periodDue.get(byStart[i - 1].id)!)]),
  );
  const held = heldIds(people.data);
  return (
    <section data-testid="summary">
      <h2>Summary</h2>
      <table data-testid="summary-grades">
        <thead>
          <tr>
            <th>Grade</th>
            <th>People</th>
            <th>Due</th>
            <th>Active</th>
          </tr>
        </thead>
        <tbody>
          {grades.map((g) => {
            const onGrade = active.filter((p) => gradeOn(p, late.today) === g);
            const due = gradeDueTotal(g, people.data, claims.data, rates.data, byGrade, floor, late);
            return (
              <tr key={g} data-testid={`summary-grade-${g}`}>
                <td>{g}</td>
                <td data-testid={`summary-grade-${g}-count`}>{onGrade.length}</td>
                <td data-testid={`summary-grade-${g}-due-total`}>{fig(due)}</td>
                <td data-testid={`summary-grade-${g}-active`}>
                  {onGrade.filter((p) => isActive(p.id, claims.data, held, today)).length}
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
            <th>Due</th>
            <th>Change</th>
          </tr>
        </thead>
        <tbody>
          {periods.data.map((p) => (
            <tr key={p.id} data-testid={`summary-period-${p.name}`}>
              <td>{p.name}</td>
              <td data-testid={`summary-period-${p.name}-due-total`}>
                {fig(periodDue.get(p.id))}
              </td>
              <td data-testid={`summary-period-${p.name}-change`}>{fig(periodChange.get(p.id))}</td>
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
              <td data-testid={`summary-status-${s}-count`}>{claims.data.filter((c) => c.status === s).length}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <p>
        Review-late claims:{' '}
        <span data-testid="summary-review-late-count">
          {claims.data.filter((c) => isReviewLate(c, reviewSla, today)).length}
        </span>
      </p>
      <p>
        Pending-late claims:{' '}
        <span data-testid="summary-pending-late-count">
          {claims.data.filter((c) => isPendingLate(c, pendingSla, today)).length}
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
          {(voidReasons.data ?? []).map((r) => (
            <tr key={r.id} data-testid={`summary-void-${r.reason}`}>
              <td>{r.reason}</td>
              <td data-testid={`summary-void-${r.reason}-count`}>
                {claims.data.filter((c) => c.status === 'VOID' && c.voidReason === r.reason).length}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

// The classic summary, shown beside the summary: per period, its due-total counting each claim by
// its status now (OPEN, PENDING and SETTLED count; a closed period shows the figure fixed when it
// closed), and the sheet's due-total with no trimming (everyone's due-total added up).
function ClassicSummary() {
  const fig = useFig();
  const people = usePeople();
  const claims = useClaims();
  const rates = useRates();
  const periods = usePeriods();
  const byGrade = useRateByGrade();
  const today = useSheetToday();
  const floor = useSheetFloor();
  const late = useSheetLate();
  const ready =
    people.isSuccess && claims.isSuccess && rates.isSuccess && periods.isSuccess && today !== '' && floor !== '' && late !== undefined;
  if (!ready) return <section data-testid="classic-summary" />;
  return (
    <section data-testid="classic-summary">
      <h2>Classic summary</h2>
      <p>
        Due total{' '}
        <strong data-testid="classic-due-total">
          {fig(sheetDueTotalClassicOf(people.data, claims.data, rates.data, byGrade, floor, late))}
        </strong>
      </p>
      <table data-testid="classic-periods">
        <thead>
          <tr>
            <th>Period</th>
            <th>Due</th>
          </tr>
        </thead>
        <tbody>
          {periods.data.map((p) => (
            <tr key={p.id} data-testid={`classic-period-${p.name}`}>
              <td>{p.name}</td>
              <td data-testid={`classic-period-${p.name}-due-total`}>
                {fig(periodDueTotalClassic(p, people.data, claims.data, rates.data, byGrade, floor, late))}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

export const contributions = [
  HomeMain.fill({ order: 30, Component: Summary }),
  HomeMain.fill({ order: 31, Component: ClassicSummary }),
];

