import { SheetBody } from '../../slots/defs/sheetBody';
import { useConsolidated } from '../consolidated/consolidated.slot';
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

// A steward's dashboard: over the sheet and all its descendants, how many claims are PENDING, how
// many are in REVIEW, and how many claims that count are overdue (the consolidated figures). Anyone
// who is not a steward sees the three cells empty.
function Dashboard({ sheetId, user }: { sheetId: string; user: string }) {
  const steward = useIsSteward(sheetId, user);
  const data = useConsolidated(sheetId).data;
  const shown = steward && data !== undefined;
  const countOf = (status: string) => data?.statusCounts[status] ?? 0;
  return (
    <section data-testid="steward-dashboard">
      <p>
        Pending: <strong data-testid="dash-pending-count">{shown ? countOf('PENDING') : ''}</strong>
        {' · '}
        In review: <strong data-testid="dash-review-count">{shown ? countOf('REVIEW') : ''}</strong>
        {' · '}
        Overdue: <strong data-testid="dash-overdue-count">{shown ? data.overdueCount : ''}</strong>
      </p>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: -95, Component: Dashboard });
