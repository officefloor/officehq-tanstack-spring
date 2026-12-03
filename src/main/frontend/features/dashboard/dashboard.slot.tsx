import { SheetView } from '../../slots/defs/sheetView';
import { useMyRole } from '../access/useAccess';
import { useSheetOverdue } from '../overdue/overdue.slot';
import { useStatusCounts } from '../summary/summary.slot';

/**
 * The steward's dashboard: over the sheet, how many claims are PENDING, how many are in REVIEW, and
 * how many claims that count are overdue (the rollup's overdue count). Shown to a user acting as a
 * steward; anyone else sees the three cells empty. As of a date, the counts and the role are as
 * they stood then.
 */
function StewardDashboard({ sheetId }: { sheetId: string }) {
  const role = useMyRole(sheetId).data?.role;
  const countOf = useStatusCounts(sheetId);
  const overdue = useSheetOverdue(sheetId).count;
  const steward = role === 'steward';
  return (
    <section data-testid="steward-dashboard">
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
            <td data-testid="dash-pending-count">{steward ? countOf('PENDING') : ''}</td>
            <td data-testid="dash-review-count">{steward ? countOf('REVIEW') : ''}</td>
            <td data-testid="dash-overdue-count">{steward ? overdue : ''}</td>
          </tr>
        </tbody>
      </table>
    </section>
  );
}

export const contribution = SheetView.fill({ order: 24, Component: StewardDashboard });
