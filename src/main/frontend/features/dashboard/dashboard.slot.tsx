import { useCallback, useEffect, useState } from 'react';
import { SheetView } from '../../slots/defs/sheetView';
import { useMyRole } from '../access/useAccess';
import { useDescendants } from '../consolidated/consolidated.slot';
import { useSheetOverdue } from '../overdue/overdue.slot';
import { useStatusCounts } from '../summary/summary.slot';

/** One sheet's own dashboard counts. */
type Counts = { pending: number; review: number; overdue: number };

/** Works out one sheet's own counts and reports them. Shows nothing. */
function SheetCounts({ sheetId, report }: { sheetId: string; report: (id: string, c: Counts) => void }) {
  const countOf = useStatusCounts(sheetId);
  const overdue = useSheetOverdue(sheetId).count;
  const pending = countOf('PENDING');
  const review = countOf('REVIEW');
  useEffect(() => {
    report(sheetId, { pending, review, overdue });
  }, [report, sheetId, pending, review, overdue]);
  return null;
}

/**
 * The steward's dashboard: over the sheet and all its descendants (children, their children, ...),
 * how many claims are PENDING, how many are in REVIEW, and how many claims that count are overdue
 * (each sheet's rollup overdue count, added up). Shown to a user acting as a steward on the sheet;
 * anyone else sees the three cells empty. As of a date, the counts and the role are as they stood
 * then.
 */
function StewardDashboard({ sheetId }: { sheetId: string }) {
  const role = useMyRole(sheetId).data?.role;
  const descendants = useDescendants(sheetId).data ?? [];
  const sheets = [sheetId, ...descendants];
  const [counts, setCounts] = useState<Record<string, Counts>>({});
  const report = useCallback((id: string, c: Counts) => {
    setCounts((prev) => ({ ...prev, [id]: c }));
  }, []);
  const sum = (pick: (c: Counts) => number) => sheets.reduce((n, id) => n + (counts[id] ? pick(counts[id]) : 0), 0);
  const steward = role === 'steward';
  return (
    <section data-testid="steward-dashboard">
      {sheets.map((id) => (
        <SheetCounts key={id} sheetId={id} report={report} />
      ))}
      <h2>Steward dashboard</h2>
      <table>
        <thead>
          <tr>
            <th>Pending</th>
            <th>Review</th>
            <th>Overdue</th>
          </tr>
        </thead>
        <tbody>
          <tr>
            <td data-testid="dash-pending-count">{steward ? sum((c) => c.pending) : ''}</td>
            <td data-testid="dash-review-count">{steward ? sum((c) => c.review) : ''}</td>
            <td data-testid="dash-overdue-count">{steward ? sum((c) => c.overdue) : ''}</td>
          </tr>
        </tbody>
      </table>
    </section>
  );
}

export const contribution = SheetView.fill({ order: 24, Component: StewardDashboard });
