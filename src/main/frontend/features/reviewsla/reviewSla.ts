import type { Claim } from '../claims/claims';
import { useSettings } from '../roles/roles';
import { addDays } from '../terms/terms';

/** A claim's review day: the sheet's today when it last went to REVIEW (from its status log), or
 *  null when it never did. */
export function reviewDay(claim: Claim): string | null {
  let day: string | null = null;
  for (const l of claim.log) {
    if (l.status === 'REVIEW') day = l.on;
  }
  return day;
}

/** Whether a claim is late for review: in REVIEW with its review day plus the review SLA (days)
 *  before the sheet's today. With no SLA (null) no claim is late. */
export function isReviewLate(claim: Claim, sla: number | null | undefined, today: string): boolean {
  if (sla === null || sla === undefined || today === '' || claim.status !== 'REVIEW') return false;
  const day = reviewDay(claim);
  return day !== null && addDays(day, sla) < today;
}

/** The sheet's review SLA in days, or null when none. */
export function useReviewSla(sheetId: string): number | null {
  return useSettings(sheetId).data?.reviewSla ?? null;
}
