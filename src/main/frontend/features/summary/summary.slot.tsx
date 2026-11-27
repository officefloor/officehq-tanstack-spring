import { usePools } from '../pools/usePools';
import { SheetBody } from '../../slots/defs/sheetBody';
import { usePeople } from '../people/usePeople';
import { isPendingLate, isReviewLate, useClaims } from '../claims/useClaims';
import { format, hundredths, personDueTotal, sumSkippingNa, useLate, useRates } from '../rates/useRates';
import { useSettings } from '../access/useAccess';
import { useSheetToday } from '../sheet/useSheet';
import { classicPeriodDueTotal, periodDueTotal, usePeriods } from '../periods/usePeriods';
import { isActive } from '../people/active.slot';
import { useVoidReasons } from '../voidReasons/useVoidReasons';
import { useSheet } from '../sheet/useSheet';
import { useState } from 'react';
import { useGradeCodes } from '../grades/useGrades';

/** Every claim status the summary counts, in the order it shows them. */
export const STATUSES = ['DRAFT', 'OPEN', 'PENDING', 'SETTLED', 'VOID', 'REVIEW'] as const;

/** How many of the sheet's claims have each status, in the order of STATUSES. */
export function useStatusCounts(sheetId: string): { status: (typeof STATUSES)[number]; count: number }[] {
  const all = useClaims(sheetId).data ?? [];
  return STATUSES.map((s) => ({ status: s, count: all.filter((c) => c.status === s).length }));
}

/**
 * The summary's per-grade figures for a sheet: the people on each grade today (retired people left
 * out), their due-totals added up (skipping n/a), and how many of them are active.
 */
export function useGradeSummary(sheetId: string): { grade: string; count: number; total: string; active: number }[] {
  const gradeCodes = useGradeCodes(sheetId);
  const people = usePeople(sheetId);
  const claims = useClaims(sheetId);
  const rates = useRates(sheetId);
  const today = useSheetToday(sheetId);
  const floor = useSettings(sheetId).data?.floor;
  const cap = useSettings(sheetId).data?.cap;
  const pools = usePools(sheetId);
  const late = useLate(sheetId);
  const allClaims = claims.data ?? [];
  const current = (people.data ?? []).filter((p) => !p.retired);
  return gradeCodes.map((g) => {
    const onGrade = current.filter((p) => p.grade === g);
    const total = sumSkippingNa(
      onGrade.map((p) => personDueTotal(p, allClaims.filter((c) => c.personId === p.id), rates.data, today, floor, late, cap,
        { claims: allClaims, people: people.data ?? [], pools: pools.data })),
    );
    const active = onGrade.filter((p) => isActive(p, allClaims.filter((c) => c.personId === p.id), today)).length;
    return { grade: g, count: onGrade.length, total, active };
  });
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
  const pendingSla = useSettings(sheetId).data?.pendingSla;
  const pendingLate = allClaims.filter((c) => isPendingLate(c, pendingSla, today)).length;

  const grades = useGradeSummary(sheetId);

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
        {' · '}
        Late pending: <strong data-testid="summary-pending-late-count">{pendingLate}</strong>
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
  const pools = usePools(sheetId);
  const late = useLate(sheetId);
  const allClaims = claims.data ?? [];

  const dueTotal = sumSkippingNa(
    (people.data ?? []).map((p) =>
      personDueTotal(p, allClaims.filter((c) => c.personId === p.id), rates.data, today, floor, late, cap,
        { claims: allClaims, people: people.data ?? [], pools: pools.data }),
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

// Lines comparing this sheet's per-grade summary due-totals with another sheet's: one per grade of
// this sheet, "<grade> <this> <other>", 0.00 where the other sheet has no one on the grade. A sheet
// that does not exist gives no lines.
function CompareLines({ sheetId, otherId }: { sheetId: string; otherId: string }) {
  const mine = useGradeSummary(sheetId);
  const otherSheet = useSheet(otherId);
  const people = usePeople(otherId);
  const claims = useClaims(otherId);
  const rates = useRates(otherId);
  const settings = useSettings(otherId);
  const theirs = useGradeSummary(otherId);
  if (!otherSheet.isSuccess || !settings.isSuccess || !people.isSuccess || !claims.isSuccess || !rates.isSuccess) return null;
  return (
    <ul data-testid="compare-lines">
      {mine.map((g) => {
        const other = theirs.find((t) => t.grade === g.grade);
        return (
          <li key={g.grade} data-testid="compare-line">
            {`${g.grade} ${g.total} ${other && other.count > 0 ? other.total : '0.00'}`}
          </li>
        );
      })}
    </ul>
  );
}

function CompareSheets({ sheetId }: { sheetId: string; user: string }) {
  const [entry, setEntry] = useState('');
  const [run, setRun] = useState<{ otherId: string; n: number } | null>(null);
  return (
    <section data-testid="compare-panel">
      <h2>Compare with another sheet</h2>
      <input data-testid="compare-sheet" value={entry} onChange={(e) => setEntry(e.target.value)} placeholder="Sheet id" />
      <button
        type="button"
        data-testid="compare"
        onClick={() => {
          const otherId = entry.trim();
          setRun((r) => (otherId === '' ? null : { otherId, n: (r?.n ?? 0) + 1 }));
        }}
      >
        Compare
      </button>
      {run && <CompareLines key={run.n} sheetId={sheetId} otherId={run.otherId} />}
    </section>
  );
}

export const contributions = [
  SheetBody.fill({ order: 30, Component: Summary }),
  SheetBody.fill({ order: 31, Component: ClassicSummary }),
  SheetBody.fill({ order: 32, Component: CompareSheets }),
];
