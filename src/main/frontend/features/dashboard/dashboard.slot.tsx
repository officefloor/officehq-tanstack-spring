import { HomeMain } from '../../slots/defs/homeMain';
import { useMyRole } from '../roles/roles';
import { useClaims } from '../claims/claims';
import { useSheetOverdue } from '../overdue/overdue.slot';

// The steward's dashboard: over the sheet, how many claims are PENDING (a steward's approval), how
// many in REVIEW, and how many claims that count are overdue. Shown to a steward only (by role or a
// delegation in force); anyone else sees the cells empty. Under an as-of date every figure, and the
// user's role, is as it stood then.

function Dashboard() {
  const role = useMyRole();
  const claims = useClaims();
  const overdue = useSheetOverdue();
  const steward = role === 'steward' && claims.isSuccess && overdue.count !== '';
  const all = claims.data ?? [];
  const pending = steward ? String(all.filter((c) => c.status === 'PENDING').length) : '';
  const review = steward ? String(all.filter((c) => c.status === 'REVIEW').length) : '';
  const late = steward ? overdue.count : '';
  return (
    <section data-testid="dashboard">
      <h2>Steward's dashboard</h2>
      <table>
        <tbody>
          <tr>
            <th>Pending</th>
            <td data-testid="dash-pending-count">{pending}</td>
          </tr>
          <tr>
            <th>In review</th>
            <td data-testid="dash-review-count">{review}</td>
          </tr>
          <tr>
            <th>Overdue</th>
            <td data-testid="dash-overdue-count">{late}</td>
          </tr>
        </tbody>
      </table>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 19, Component: Dashboard });
