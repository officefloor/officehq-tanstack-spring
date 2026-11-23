import type { Claim } from '../claims/claims';
import { countsFor, isOpen } from '../claims/claims';
import type { Person } from '../people/people';
import { countingFigure } from '../rates/rates';
import type { RateOn } from '../rates/rates';
import { DEFAULT_LATE_PCT, DEFAULT_TERMS, useSettings } from '../roles/roles';
import { hundredths, roundBy, roundingOn } from '../rates/rates';
import type { RoundsBy } from '../rates/rates';
import { useClaims } from '../claims/claims';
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

/** Whether a claim is overdue: open (OPEN or PENDING) with its due-by before the sheet's today. */
export const isOverdue = (claim: Claim, terms: number, today: string): boolean =>
  isOpen(claim) && today !== '' && dueBy(claim, terms) < today;

/** What a late charge depends on: the late percent (hundredths), the terms, the sheet's today and
 *  how each claim rounds. */
export type Late = { pct: bigint; terms: number; today: string; roundsBy: RoundsBy };

/** The day a claim rounds by: a correction's is the date of its person's claim with the number it
 *  corrects, any other claim's its own date. */
export function roundingDay(claim: Claim, claims: Claim[]): string {
  if (claim.corrects === null || claim.corrects === undefined) return claim.date;
  const corrected = claims.find((c) => c.personId === claim.personId && c.number === claim.corrects);
  return corrected ? corrected.date : claim.date;
}

/** How each claim's live figures round: half up when the day it rounds by is before the sheet's
 *  policy date (blank: the sheet's today), else half to even. */
export function useRoundsBy(sheetId: string, user: string): RoundsBy {
  const policy = useSettings(sheetId).data?.policyDate ?? null;
  const today = useSheetToday(sheetId, user);
  const claims = useClaims(sheetId).data ?? [];
  const policyDate = policy ?? today;
  return (claim) => roundingOn(roundingDay(claim, claims), policyDate);
}

/** The sheet's late percent, terms and today, and how each claim rounds. */
export function useLate(sheetId: string, user: string): Late {
  const settings = useSettings(sheetId).data;
  const today = useSheetToday(sheetId, user);
  const roundsBy = useRoundsBy(sheetId, user);
  return {
    pct: hundredths(settings?.latePct ?? DEFAULT_LATE_PCT),
    terms: settings?.terms ?? DEFAULT_TERMS,
    today,
    roundsBy,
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
 *  every full 30 days past its due-by, rounded as the claim rounds by the policy date; 0 when not overdue or no figure. */
export function lateCharge(claim: Claim, figure: bigint | null, late: Late): bigint {
  // A correction (a negative amount) carries no late charge.
  if (figure === null || late.pct === 0n || hundredths(claim.amount) < 0n || !isOverdue(claim, late.terms, late.today)) return 0n;
  const periods = BigInt(Math.floor(daysBetween(dueBy(claim, late.terms), late.today) / 30));
  // hundredths × hundredths × periods = 1/10000 units of the result × 100; back to hundredths
  return roundBy(figure * late.pct * periods, late.roundsBy(claim));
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
    total += withLate(c, countingFigure(c, person, rate, floor, late.roundsBy), late) ?? 0n;
  }
  return { count, total };
}
