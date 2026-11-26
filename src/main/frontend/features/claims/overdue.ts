import { isOpen, type ClaimView } from './useClaims';

/** A claim's due-by (YYYY-MM-DD): fixed when it was created, the terms-th business day after its date
 *  (skipping Saturdays, Sundays and the sheet's holidays), by the terms of its person's grade then. */
export function dueBy(c: ClaimView): string {
  return c.dueBy;
}

/** A claim is overdue when it is open (OPEN or PENDING), not deferred, and its due-by is before the sheet's today. */
export function isOverdue(c: ClaimView, today: string): boolean {
  return isOpen(c) && !c.deferred && today !== '' && dueBy(c) < today;
}
