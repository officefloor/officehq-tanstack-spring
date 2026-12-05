import type { Claim } from './claimsQuery';
import { addDays } from './overdue';

/** Whether a claim is late for review: it is REVIEW, the sheet has a review SLA (days; null or
 *  undefined for none), and its review day (the sheet's today when it went to REVIEW) plus the SLA
 *  is before the sheet's today. */
export function isReviewLate(claim: Claim, today: string, sla: number | null | undefined): boolean {
  if (claim.status !== 'REVIEW' || sla === null || sla === undefined || !claim.reviewDay || !today) return false;
  return addDays(claim.reviewDay, sla) < today;
}

/** How many of the claims are late for review. */
export function reviewLateCount(claims: Claim[], today: string, sla: number | null | undefined): number {
  return claims.filter((c) => isReviewLate(c, today, sla)).length;
}
