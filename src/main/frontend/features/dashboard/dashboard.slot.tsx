import { HomeMain } from '../../slots/defs/homeMain';
import { useCurrentUser } from '../session/session';
import { useActingRole } from '../settings/settings';
import { useConsolidatedFigures } from '../consolidated/consolidated';

// The steward's dashboard: over the sheet and all its descendants (each sheet as it itself shows
// its figures, at its own today, as the store holds it now), how many claims are PENDING, how many
// are in REVIEW, and how many overdue claims count (each sheet's count as its own totals show it),
// added up over the tree. It is shown to a user acting as a steward of this sheet (by role or a
// delegation covering the sheet's today); anyone else sees the cells empty. Under an as-of date
// everything here is re-read as the tree stood then, so the counts and the user's role are those
// of that date.
function Dashboard({ sheetId }: { sheetId: string }) {
  const [user] = useCurrentUser();
  const role = useActingRole(sheetId, user);
  const all = useConsolidatedFigures(sheetId).data;
  const steward = user !== '' && role === 'steward' && all !== undefined;
  const sum = (f: (x: NonNullable<typeof all>[number]) => number) => (all ?? []).reduce((a, x) => a + f(x), 0);

  return (
    <section data-testid="dashboard">
      <h2>Steward's dashboard</h2>
      <table>
        <thead>
          <tr><th>Pending</th><th>In review</th><th>Overdue</th></tr>
        </thead>
        <tbody>
          <tr>
            <td data-testid="dash-pending-count">{steward ? sum((x) => x.statusCounts.PENDING ?? 0) : ''}</td>
            <td data-testid="dash-review-count">{steward ? sum((x) => x.statusCounts.REVIEW ?? 0) : ''}</td>
            <td data-testid="dash-overdue-count">{steward ? sum((x) => x.overdueCount) : ''}</td>
          </tr>
        </tbody>
      </table>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 24, Component: Dashboard });
