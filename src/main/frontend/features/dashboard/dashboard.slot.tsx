import { SheetBody } from '../../slots/defs/sheetBody';
import { useStatusCounts } from '../summary/summary.slot';
import { useSheetOverdue } from '../claims/overdue.slot';
import { useDelegations, useRoles } from '../access/useAccess';
import { useSheetToday } from '../sheet/useSheet';

/**
 * Whether the user acts as a steward on the sheet: given the steward role, or a delegation to them
 * is in force on the sheet's today (as the server rules it). Under an as-of date the roles,
 * delegations and today are the sheet's as it stood then, so this is the role the user had then.
 */
export function useIsSteward(sheetId: string, user: string): boolean {
  const roles = useRoles(sheetId);
  const delegations = useDelegations(sheetId);
  const today = useSheetToday(sheetId);
  const me = user.trim();
  if (roles.data?.some((r) => r.name === me && r.role === 'steward')) return true;
  return today !== '' && (delegations.data ?? []).some((d) => d.name === me && d.from <= today && today <= d.to);
}

// A steward's dashboard: over the sheet, how many claims are PENDING, how many are in REVIEW, and
// how many claims that count are overdue (the same figures the summary and the overdue roll-up
// show). Anyone who is not a steward sees the three cells empty.
function Dashboard({ sheetId, user }: { sheetId: string; user: string }) {
  const steward = useIsSteward(sheetId, user);
  const statusCounts = useStatusCounts(sheetId);
  const overdue = useSheetOverdue(sheetId);
  const countOf = (status: string) => statusCounts.find((s) => s.status === status)?.count ?? 0;
  return (
    <section data-testid="steward-dashboard">
      <p>
        Pending: <strong data-testid="dash-pending-count">{steward ? countOf('PENDING') : ''}</strong>
        {' · '}
        In review: <strong data-testid="dash-review-count">{steward ? countOf('REVIEW') : ''}</strong>
        {' · '}
        Overdue: <strong data-testid="dash-overdue-count">{steward ? overdue.count : ''}</strong>
      </p>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: -95, Component: Dashboard });
