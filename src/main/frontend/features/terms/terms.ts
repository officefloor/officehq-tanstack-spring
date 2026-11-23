import type { Claim } from '../claims/claims';
import { countsFor } from '../claims/claims';
import type { Person } from '../people/people';
import { countingFigure } from '../rates/rates';
import type { RateOn } from '../rates/rates';
import { DEFAULT_LATE_PCT, DEFAULT_TERMS, useSettings } from '../roles/roles';
import { hundredths } from '../rates/rates';
import { useSheetToday } from '../sheet/sheetToday';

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

/** What a late charge depends on: the late percent (hundredths), the terms and the sheet's today. */
export type Late = { pct: bigint; terms: number; today: string };

/** The sheet's late percent, terms and today. */
export function useLate(sheetId: string, user: string): Late {
  const settings = useSettings(sheetId).data;
  const today = useSheetToday(sheetId, user);
  return {
    pct: hundredths(settings?.latePct ?? DEFAULT_LATE_PCT),
    terms: settings?.terms ?? DEFAULT_TERMS,
    today,
  };
}

/** Whole days from one yyyy-mm-dd to a later one. */
function daysBetween(from: string, to: string): number {
  const utc = (d: string) => {
    const [y, m, dd] = d.split('-').map(Number);
    return Date.UTC(y, m - 1, dd);
  };
  return Math.round((utc(to) - utc(from)) / 86_400_000);
}

/** An overdue claim's late charge on its figure (hundredths): the late percent of the figure for
 *  every full 30 days past its due-by, rounded half to even; 0 when not overdue or no figure. */
export function lateCharge(claim: Claim, figure: bigint | null, late: Late): bigint {
  if (figure === null || late.pct === 0n || !isOverdue(claim, late.terms, late.today)) return 0n;
  const periods = BigInt(Math.floor(daysBetween(dueBy(claim, late.terms), late.today) / 30));
  // hundredths × hundredths × periods = 1/10000 units of the result × 100; back to hundredths
  const product = figure * late.pct * periods;
  const q = product / 10000n;
  const r = product % 10000n;
  return r > 5000n || (r === 5000n && q % 2n === 1n) ? q + 1n : q;
}

/** A figure with its late charge added on top; null stays null. */
export function withLate(claim: Claim, figure: bigint | null, late: Late): bigint | null {
  return figure === null ? null : figure + lateCharge(claim, figure, late);
}

/** The overdue claims that count (a held person's OPEN claims do not), as a count and the sum of
 *  their figures (with late charges) in hundredths. */
export function overdue(
  claims: Claim[],
  person: Person,
  terms: number,
  today: string,
  rate: RateOn,
  floor: bigint,
  late: Late,
): { count: number; total: bigint } {
  let count = 0;
  let total = 0n;
  for (const c of claims) {
    if (c.personId !== person.id || !countsFor(c, person) || !isOverdue(c, terms, today)) continue;
    count += 1;
    total += withLate(c, countingFigure(c, person, rate, floor), late) ?? 0n;
  }
  return { count, total };
}
