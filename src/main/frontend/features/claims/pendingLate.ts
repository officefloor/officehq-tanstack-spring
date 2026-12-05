import type { Claim } from './claimsQuery';
import { addDays } from './overdue';

/** Whether a PENDING claim is late: the sheet has a pending SLA (days; null or undefined for none),
 *  and its pending day (the sheet's today when it last went to PENDING) plus the SLA is before the
 *  sheet's today. */
export function isPendingLate(claim: Claim, today: string, sla: number | null | undefined): boolean {
  if (claim.status !== 'PENDING' || sla === null || sla === undefined || !claim.pendingDay || !today) return false;
  return addDays(claim.pendingDay, sla) < today;
}

/** How many of the claims are pending late. */
export function pendingLateCount(claims: Claim[], today: string, sla: number | null | undefined): number {
  return claims.filter((c) => isPendingLate(c, today, sla)).length;
}
