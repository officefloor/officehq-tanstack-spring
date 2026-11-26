import { isOpen, type ClaimView } from './useClaims';

/** The terms in days a sheet starts with, until changed. */
export const DEFAULT_TERMS = 14;

/** A claim's due-by (YYYY-MM-DD): its date plus the sheet's terms in days. */
export function dueBy(date: string, terms: number): string {
  const [y, m, d] = date.split('-').map(Number);
  return new Date(Date.UTC(y, m - 1, d + terms)).toISOString().slice(0, 10);
}

/** A claim is overdue when it is open (OPEN or PENDING) and its due-by is before the sheet's today. */
export function isOverdue(c: ClaimView, terms: number, today: string): boolean {
  return isOpen(c) && today !== '' && dueBy(c.date, terms) < today;
}
