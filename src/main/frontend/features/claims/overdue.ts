import { isOpen, type ClaimView } from './useClaims';

/** A claim's due-by (YYYY-MM-DD): fixed when it was created, its date plus the terms of its person's
 *  grade then (the grade's own terms, else the sheet's). */
export function dueBy(c: ClaimView): string {
  return c.dueBy;
}

/** A claim is overdue when it is open (OPEN or PENDING), not deferred, and its due-by is before the sheet's today. */
export function isOverdue(c: ClaimView, today: string): boolean {
  return isOpen(c) && !c.deferred && today !== '' && dueBy(c) < today;
}
