import { isOpen, type ClaimView } from './useClaims';
import { settingOn, type DatedValue } from '../access/useAccess';

/** A claim's due-by (YYYY-MM-DD): fixed when it was created, the terms-th business day after its date
 *  (skipping Saturdays, Sundays and the sheet's holidays), by the terms in force on the day
 *  it was created (the sheet's today then): its person's own, else their grade's, else the sheet's. */
export function dueBy(c: ClaimView): string {
  return c.dueBy;
}

/** The grade's grace days (grace-<grade>, a dated setting; none: 0) in force on the date. */
export function graceOn(history: DatedValue[] | undefined, grade: string | undefined, date: string): number {
  if (grade === undefined) return 0;
  const v = settingOn(history, `grace-${grade}`, date, null);
  return v === null || v === '' ? 0 : Number(v);
}

/** The date (YYYY-MM-DD) a claim's lateness counts from: its due-by plus the grace days in force on the
 *  claim's date for its person's grade on that date. The due-by shown is unchanged. */
export function overdueFrom(c: ClaimView, grade?: string, history?: DatedValue[]): string {
  const days = graceOn(history, grade, c.date);
  if (days === 0) return dueBy(c);
  const [y, m, d] = dueBy(c).split('-').map(Number);
  return new Date(Date.UTC(y, m - 1, d + days)).toISOString().slice(0, 10);
}

/** A claim is overdue when it is open (OPEN or PENDING), not deferred, and its due-by plus its grace days
 *  (see overdueFrom; `grade` is its person's grade on the claim's date) is before the sheet's today. */
export function isOverdue(c: ClaimView, today: string, grade?: string, history?: DatedValue[]): boolean {
  return isOpen(c) && !c.deferred && today !== '' && overdueFrom(c, grade, history) < today;
}
