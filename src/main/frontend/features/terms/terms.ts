import type { Claim } from '../claims/claims';
import { boundByStatement, countsFor, isOpen } from '../claims/claims';
import type { Person } from '../people/people';
import { countingFigure } from '../rates/rates';
import type { RateOn } from '../rates/rates';
import { DEFAULT_LATE_PCT, useSettings, valueOn } from '../roles/roles';
import type { FloorOn } from '../rates/rates';
import { floored, hundredths, roundBy, roundingOn } from '../rates/rates';
import type { RoundsBy } from '../rates/rates';
import { useClaims } from '../claims/claims';
import { useSheetToday } from '../sheet/sheetToday';
import { gradeOn, usePeople } from '../people/people';

/** A day (yyyy-mm-dd) plus a number of days, as yyyy-mm-dd. */
export function addDays(day: string, days: number): string {
  const [y, m, d] = day.split('-').map(Number);
  return new Date(Date.UTC(y, m - 1, d + days)).toISOString().slice(0, 10);
}

/** A claim's due-by: fixed when the claim was created, from the terms of its person's grade on its date. */
export const dueBy = (claim: Claim): string => claim.dueBy;

/** The day a claim's lateness counts from: its due-by plus the grace days of its person's grade in
 *  force on the claim's date, as in force on that date (none: its due-by). */
export const lateFrom = (claim: Claim, late: Late): string => {
  const grace = late.grace(claim);
  return grace > 0 ? addDays(dueBy(claim), grace) : dueBy(claim);
};

/** Whether a claim is overdue: open (OPEN or PENDING), not deferred, with its due-by plus any grace
 *  (see lateFrom) before the sheet's today. */
export const isOverdue = (claim: Claim, late: Late): boolean =>
  isOpen(claim) && !claim.deferred && late.today !== '' && lateFrom(claim, late) < late.today;

/** What a late charge depends on: the late percent (hundredths), the sheet's today, how each
 *  claim rounds and each claim's grace days. */
export type Late = { pct: (day: string) => bigint; today: string; roundsBy: RoundsBy; grace: (claim: Claim) => number };

/** The day a claim rounds by: a correction's is the date of its person's claim with the number it
 *  corrects, any other claim's its own date. */
export function roundingDay(claim: Claim, claims: Claim[]): string {
  if (claim.corrects === null || claim.corrects === undefined) return claim.date;
  const corrected = claims.find((c) => c.personId === claim.personId && c.number === claim.corrects);
  return corrected ? corrected.date : claim.date;
}

/** How each claim's live figures round: by the rounding mode in force on the day it rounds by when
 *  there is one, else half up when that day is before the sheet's policy date (blank: the sheet's
 *  today), else half to even. */
export function useRoundsBy(sheetId: string, user: string): RoundsBy {
  const settings = useSettings(sheetId).data;
  const policy = settings?.policyDate ?? null;
  const today = useSheetToday(sheetId, user);
  const claims = useClaims(sheetId).data ?? [];
  const policyDate = policy ?? today;
  return (claim) => {
    const day = roundingDay(claim, claims);
    const mode = valueOn(settings, 'rounding', day, null);
    if (mode === 'half-up') return 'up';
    if (mode === 'half-even') return 'even';
    return roundingOn(day, policyDate);
  };
}

/** The sheet's late percent and today, and how each claim rounds. */
export function useLate(sheetId: string, user: string): Late {
  const settings = useSettings(sheetId).data;
  const today = useSheetToday(sheetId, user);
  const roundsBy = useRoundsBy(sheetId, user);
  const people = usePeople(sheetId).data ?? [];
  return {
    // The late percent in force on a day (the latest from-date on or before it, else 0.00).
    pct: (day) => hundredths(valueOn(settings, 'late-pct', day, null) ?? DEFAULT_LATE_PCT),
    today,
    roundsBy,
    // The grace of the claim's person's grade on the claim's date (grace-<grade>), as in force then.
    grace: (claim) => {
      const person = people.find((p) => p.id === claim.personId);
      if (!person) return 0;
      const v = valueOn(settings, `grace-${gradeOn(person, claim.date)}`, claim.date, null);
      return v === null || v === '' ? 0 : Number(v);
    },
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

/** An overdue claim's late charge on its figure (hundredths): for each full 30 days past its due-by,
 *  the late percent in force on that boundary date of the figure plus the charges of the boundaries
 *  before it (compounding), each rounded as the claim rounds by the policy date; 0 when not overdue or no figure. */
export function lateCharge(claim: Claim, figure: bigint | null, late: Late): bigint {
  // A correction (a negative amount) carries no late charge.
  // A claim whose late charge a steward waived bears none, whatever its overdue state.
  if (figure === null) return 0n;
  // An open claim bound by a statement bears the late charge it was bound to, as shown then.
  if (boundByStatement(claim) && claim.statedLate !== null && isOpen(claim)) return hundredths(claim.statedLate);
  if (claim.waived || hundredths(claim.amount) < 0n || !isOverdue(claim, late)) return 0n;
  const from = lateFrom(claim, late);
  const periods = Math.floor(daysBetween(from, late.today) / 30);
  const rounds = late.roundsBy(claim);
  let total = 0n;
  for (let k = 1; k <= periods; k += 1) {
    // Each full 30 days bears the late percent in force on its boundary date, compounding; 0.00 adds nothing.
    const pct = late.pct(addDays(from, 30 * k));
    // hundredths × hundredths = 1/10000 units of the result × 100; back to hundredths
    if (pct !== 0n) total += roundBy((figure + total) * pct, rounds);
  }
  return total;
}

/** A claim's due from its figure: a settled claim's frozen figure as it is; else the figure (the
 *  rate figure, or the one a statement bound) raised first to the floor in force on the claim's date
 *  (a correction has no floor), plus the late charge worked out on that floored figure. Null stays null. */
export function withLate(claim: Claim, figure: bigint | null, late: Late, floor: FloorOn): bigint | null {
  if (figure === null) return null;
  if (claim.settledDue !== null) return figure;
  const base = floored(claim, figure, floor) as bigint;
  return base + lateCharge(claim, base, late);
}

/** The overdue claims that count (as {@link countsFor}; a hold takes nothing out), as a count and the sum of
 *  their figures (with late charges) in hundredths. */
export function overdue(
  claims: Claim[],
  person: Person,
  today: string,
  rate: RateOn,
  floor: FloorOn,
  late: Late,
): { count: number; total: bigint } {
  let count = 0;
  let total = 0n;
  for (const c of claims) {
    if (c.personId !== person.id || !countsFor(c, person) || !isOverdue(c, { ...late, today })) continue;
    count += 1;
    total += withLate(c, countingFigure(c, person, rate, late.roundsBy), late, floor) ?? 0n;
  }
  return { count, total };
}
