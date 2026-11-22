import { SheetPanels } from '../../slots/defs/sheetPanels';
import { useRoleOf } from '../access/access';
import { useClaims } from '../claims/claims';
import { useDues } from '../due/due';

/**
 * The steward's dashboard: how many of the sheet's claims are PENDING, how many in REVIEW, and how
 * many counted claims are overdue. A user who is not a steward (on the sheet's today, or the as-of
 * date) sees the cells empty.
 */
function Dashboard({ user, sheet }: { user: string; sheet: string }) {
  const role = useRoleOf(sheet, user);
  const claims = useClaims(sheet);
  const dues = useDues(sheet);

  const steward = role.data?.role === 'steward';
  const count = (status: string) =>
    steward && claims.data ? String(claims.data.filter((c) => c.status === status).length) : '';

  return (
    <section data-testid="dashboard">
      <h2>Steward dashboard</h2>
      <p>
        Pending: <strong data-testid="dash-pending-count">{count('PENDING')}</strong>{' '}
        Review: <strong data-testid="dash-review-count">{count('REVIEW')}</strong>{' '}
        Overdue: <strong data-testid="dash-overdue-count">{steward && dues.data ? String(dues.data.overdue.count) : ''}</strong>
      </p>
    </section>
  );
}

export const contribution = SheetPanels.fill({ order: 31, Component: Dashboard });
