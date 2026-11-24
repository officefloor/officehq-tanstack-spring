import { HomeMain } from '../../slots/defs/homeMain';
import { useCurrentUser } from '../session/session';
import { useActingRole } from '../settings/settings';
import { useClaims } from '../claims/claims';
import { statusCounts, useSheetTotals } from '../claims/totals';

// The steward's dashboard: over the sheet, how many claims are PENDING, how many are in REVIEW, and
// how many overdue claims count (the same count the sheet's totals show). It is shown to a user
// acting as a steward (by role or a delegation covering the sheet's today); anyone else sees the
// cells empty. Under an as-of date everything here is re-read as the sheet stood then, so the
// counts and the user's role are those of that date.
function Dashboard({ sheetId }: { sheetId: string }) {
  const [user] = useCurrentUser();
  const role = useActingRole(sheetId, user);
  const claims = useClaims(sheetId).data ?? [];
  const totals = useSheetTotals(sheetId);
  const steward = user !== '' && role === 'steward';
  const byStatus = statusCounts(claims);

  return (
    <section data-testid="dashboard">
      <h2>Steward's dashboard</h2>
      <table>
        <thead>
          <tr><th>Pending</th><th>In review</th><th>Overdue</th></tr>
        </thead>
        <tbody>
          <tr>
            <td data-testid="dash-pending-count">{steward ? byStatus.PENDING : ''}</td>
            <td data-testid="dash-review-count">{steward ? byStatus.REVIEW : ''}</td>
            <td data-testid="dash-overdue-count">{steward ? totals.overdueCount : ''}</td>
          </tr>
        </tbody>
      </table>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 24, Component: Dashboard });
