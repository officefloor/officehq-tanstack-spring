import { ClaimRow } from '../../slots/defs/claimRow';
import type { Claim } from '../claims/claims';
import type { Person } from '../people/people';
import { useSheetToday } from '../sheet/sheetToday';
import { isReviewLate, useReviewSla } from './reviewSla';

/** Whether the claim is late for review under the sheet's review SLA. */
function ClaimReviewLate({ sheetId, user, claim }: { sheetId: string; user: string; person: Person; claim: Claim }) {
  const sla = useReviewSla(sheetId);
  const today = useSheetToday(sheetId, user);
  return (
    <span>
      review late <span data-testid="claim-review-late">{isReviewLate(claim, sla, today) ? 'yes' : 'no'}</span>
    </span>
  );
}

export const contribution = ClaimRow.fill({ order: 31, Component: ClaimReviewLate });
