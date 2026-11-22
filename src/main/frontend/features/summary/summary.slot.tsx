import { SheetPanels } from '../../slots/defs/sheetPanels';
import { useClaims } from '../claims/claims';
import { useDues } from '../due/due';
import { useSheetGrades } from '../grades/grades';
import { usePeople } from '../people/people';
import { type Period, usePeriods } from '../periods/periods';
import { useVoidReasons } from '../voidreasons/voidReasons';

/** The statuses the summary counts, in the order shown. */
const STATUSES = ['DRAFT', 'OPEN', 'PENDING', 'SETTLED', 'VOID', 'REVIEW'] as const;

/** A money figure as shown ("12.34", possibly negative) in cents; "n/a" or blank counts as nothing. */
function cents(value: string | undefined): number {
  if (!value || !/^-?\d+(\.\d{1,2})?$/.test(value)) return 0;
  const negative = value.startsWith('-');
  const [whole, frac = ''] = value.replace('-', '').split('.');
  const c = Number(whole) * 100 + Number(frac.padEnd(2, '0'));
  return negative ? -c : c;
}

/** Cents as a money figure with two decimals. */
function money(c: number): string {
  const sign = c < 0 ? '-' : '';
  const a = Math.abs(c);
  return `${sign}${Math.floor(a / 100)}.${String(a % 100).padStart(2, '0')}`;
}

/** The period starting latest before the given one (ties broken by id), or none for the earliest. */
function previousPeriod(periods: Period[], p: Period): Period | undefined {
  const before = (a: Period, b: Period) => a.from < b.from || (a.from === b.from && a.id < b.id);
  return periods.filter((q) => before(q, p)).reduce<Period | undefined>((best, q) => (!best || before(best, q) ? q : best), undefined);
}

/**
 * The sheet's summary, worked out from the same figures the lists show: per grade, the people on
 * it today (retired people excluded) and their due-totals added up (n/a skipped) and how many of them are active; per period, its
 * due-total and its change from the period before it by start date; per status, how many claims have it; per void reason on the list, how many VOID claims were voided with it.
 */
function Summary({ sheet }: { user: string; sheet: string }) {
  const people = usePeople(sheet);
  const dues = useDues(sheet);
  const periods = usePeriods(sheet);
  const claims = useClaims(sheet);
  const voidReasons = useVoidReasons(sheet);
  const grades = useSheetGrades(sheet);

  const ready = people.data && dues.data;
  const current = (people.data ?? []).filter((p) => p.retiredFrom === null);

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
          {grades.map((g) => {
            const onGrade = current.filter((p) => p.grade === g);
            const total = onGrade.reduce((sum, p) => sum + cents(dues.data?.people[p.id]), 0);
            return (
              <tr key={g} data-testid={`summary-grade-${g}`}>
                <td>{g}</td>
                <td data-testid={`summary-grade-${g}-count`}>{ready ? String(onGrade.length) : ''}</td>
                <td data-testid={`summary-grade-${g}-due-total`}>{ready ? money(total) : ''}</td>
                <td data-testid={`summary-grade-${g}-active`}>
                  {ready ? String(onGrade.filter((p) => dues.data?.active?.[p.id]).length) : ''}
                </td>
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
          {(periods.data ?? []).map((p) => {
            const due = (name: string) => dues.data?.periods?.[name] ?? '0.00';
            const prev = previousPeriod(periods.data ?? [], p);
            return (
            <tr key={p.id} data-testid={`summary-period-${p.name}`}>
              <td>{p.name}</td>
              <td data-testid={`summary-period-${p.name}-due-total`}>
                {dues.data ? due(p.name) : ''}
              </td>
              <td data-testid={`summary-period-${p.name}-change`}>
                {dues.data && prev ? money(cents(due(p.name)) - cents(due(prev.name))) : ''}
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
            <tr key={s} data-testid={`summary-status-${s}`}>
              <td>{s}</td>
              <td data-testid={`summary-status-${s}-count`}>
                {claims.data ? String(claims.data.filter((c) => c.status === s).length) : ''}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
      <p>
        Late in review:{' '}
        <span data-testid="summary-review-late-count">
          {claims.data ? String(claims.data.filter((c) => c.reviewLate).length) : ''}
        </span>
      </p>
      <p>
        Late in pending:{' '}
        <span data-testid="summary-pending-late-count">
          {claims.data ? String(claims.data.filter((c) => c.pendingLate).length) : ''}
        </span>
      </p>
      <table>
        <thead>
          <tr>
            <th>Void reason</th>
            <th>Claims</th>
          </tr>
        </thead>
        <tbody>
          {(voidReasons.data ?? []).map((r) => (
            <tr key={r} data-testid={`summary-void-${r}`}>
              <td>{r}</td>
              <td data-testid={`summary-void-${r}-count`}>
                {claims.data
                  ? String(claims.data.filter((c) => c.status === 'VOID' && c.voidReason === r).length)
                  : ''}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

export const contribution = SheetPanels.fill({ order: 30, Component: Summary });
