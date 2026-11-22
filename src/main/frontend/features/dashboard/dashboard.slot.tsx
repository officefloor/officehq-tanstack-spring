import { SheetPanels } from '../../slots/defs/sheetPanels';
import { useRoleOf } from '../access/access';
import { useConsolidated } from '../consolidated/consolidated';

/**
 * The steward's dashboard, over the sheet and all its descendants: how many claims are PENDING, how
 * many in REVIEW, and how many counted claims are overdue. A user who is not a steward of the sheet
 * (on the sheet's today, or the as-of date) sees the cells empty.
 */
function Dashboard({ user, sheet }: { user: string; sheet: string }) {
  const role = useRoleOf(sheet, user);
  const figures = useConsolidated(sheet);

  const steward = role.data?.role === 'steward';
  const d = steward ? figures.data : undefined;
  const count = (status: string) => (d ? String(d.statuses[status] ?? 0) : '');

  return (
    <section data-testid="dashboard">
      <h2>Steward dashboard</h2>
      <p>
        Pending: <strong data-testid="dash-pending-count">{count('PENDING')}</strong>{' '}
        Review: <strong data-testid="dash-review-count">{count('REVIEW')}</strong>{' '}
        Overdue: <strong data-testid="dash-overdue-count">{d ? String(d.overdueCount) : ''}</strong>
      </p>
    </section>
  );
}

export const contribution = SheetPanels.fill({ order: 31, Component: Dashboard });
