import type { Claim } from '../claims/claims';
import { useSettings } from '../roles/roles';
import { addDays } from '../terms/terms';

/** A claim's pending day: the sheet's today when it last went to PENDING (from its status log), or
 *  null when it never did. */
export function pendingDay(claim: Claim): string | null {
  let day: string | null = null;
  for (const l of claim.log) {
    if (l.status === 'PENDING') day = l.on;
  }
  return day;
}

/** Whether a claim is pending late: PENDING with its pending day plus the pending SLA (days)
 *  before the sheet's today. With no SLA (null) no claim is late. */
export function isPendingLate(claim: Claim, sla: number | null | undefined, today: string): boolean {
  if (sla === null || sla === undefined || today === '' || claim.status !== 'PENDING') return false;
  const day = pendingDay(claim);
  return day !== null && addDays(day, sla) < today;
}

/** The sheet's pending SLA in days, or null when none. */
export function usePendingSla(sheetId: string): number | null {
  return useSettings(sheetId).data?.pendingSla ?? null;
}
