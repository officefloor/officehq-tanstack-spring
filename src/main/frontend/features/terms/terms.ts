import type { Claim } from '../claims/claims';
import { countsFor } from '../claims/claims';
import type { Person } from '../people/people';
import { countingFigure } from '../rates/rates';
import type { RateOn } from '../rates/rates';
import { DEFAULT_TERMS, useSettings } from '../roles/roles';

/** The sheet's terms in days: a claim's due-by is its date plus these. */
export function useTerms(sheetId: string): number {
  return useSettings(sheetId).data?.terms ?? DEFAULT_TERMS;
}

/** A day (yyyy-mm-dd) plus a number of days, as yyyy-mm-dd. */
export function addDays(day: string, days: number): string {
  const [y, m, d] = day.split('-').map(Number);
  return new Date(Date.UTC(y, m - 1, d + days)).toISOString().slice(0, 10);
}

/** A claim's due-by: its date plus the terms. */
export const dueBy = (claim: Claim, terms: number): string => addDays(claim.date, terms);

/** Whether a claim is overdue: OPEN with its due-by before the sheet's today. */
export const isOverdue = (claim: Claim, terms: number, today: string): boolean =>
  claim.status === 'OPEN' && today !== '' && dueBy(claim, terms) < today;

/** The overdue claims that count (a held person's OPEN claims do not), as a count and the sum of
 *  their figures in hundredths. */
export function overdue(
  claims: Claim[],
  person: Person,
  terms: number,
  today: string,
  rate: RateOn,
  floor: bigint,
): { count: number; total: bigint } {
  let count = 0;
  let total = 0n;
  for (const c of claims) {
    if (c.personId !== person.id || !countsFor(c, person) || !isOverdue(c, terms, today)) continue;
    count += 1;
    total += countingFigure(c, person, rate, floor) ?? 0n;
  }
  return { count, total };
}
