import { SheetBody } from '../../slots/defs/sheetBody';
import { useSheetTotals, useStatusCounts } from '../claims/useSheetTotals';
import { isStewardOn, useDelegations, useRoles } from '../roles/useRoles';
import { useSheetToday } from '../sheet/useSheet';

/**
 * The steward's dashboard: how many claims on the sheet are PENDING, how many in REVIEW, and how many
 * overdue claims count (the sheet's overdue count). Each is worked out by the same code as the figure
 * it repeats. Blank to a user who is not a steward (given the role, or under a delegation covering the
 * sheet's today). Under an as-of date every read is as of then, so the counts, and the role, are as
 * they stood then.
 */
function Dashboard({ sheetId, user }: { sheetId: string; user: string }) {
  const roles = useRoles(sheetId);
  const delegations = useDelegations(sheetId);
  const today = useSheetToday(sheetId);
  const byStatus = useStatusCounts(sheetId);
  const { overdueCount } = useSheetTotals(sheetId);
  const steward = roles.isSuccess && delegations.isSuccess
    && isStewardOn(roles.data, delegations.data, user, today);
  return (
    <p data-testid="dashboard">
      Pending: <strong data-testid="dash-pending-count">{steward ? byStatus.PENDING : ''}</strong>{' '}
      Review: <strong data-testid="dash-review-count">{steward ? byStatus.REVIEW : ''}</strong>{' '}
      Overdue: <strong data-testid="dash-overdue-count">{steward ? overdueCount : ''}</strong>
    </p>
  );
}

export const contribution = SheetBody.fill({ order: -8, Component: Dashboard });
