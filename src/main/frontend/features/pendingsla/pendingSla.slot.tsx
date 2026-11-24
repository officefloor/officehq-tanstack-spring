import { ClaimRow } from '../../slots/defs/claimRow';
import type { Claim } from '../claims/claims';
import type { Person } from '../people/people';
import { useSheetToday } from '../sheet/sheetToday';
import { isPendingLate, usePendingSla } from './pendingSla';

/** Whether the claim is pending late under the sheet's pending SLA. */
function ClaimPendingLate({ sheetId, user, claim }: { sheetId: string; user: string; person: Person; claim: Claim }) {
  const sla = usePendingSla(sheetId);
  const today = useSheetToday(sheetId, user);
  return (
    <span>
      pending late <span data-testid="claim-pending-late">{isPendingLate(claim, sla, today) ? 'yes' : 'no'}</span>
    </span>
  );
}

export const contribution = ClaimRow.fill({ order: 32, Component: ClaimPendingLate });
