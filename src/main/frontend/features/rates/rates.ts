import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { liveKey, useLiveReads } from '../../api/liveReads';
import type { Grade, GradeOn } from '../people/people';

/** A grade's rate as the store holds it: a percent with two decimals, in force from its from-date
 *  (YYYY-MM-DD; null: from the beginning of time) through its to-date (null: until the grade's next one). */
/** `version` is how many versions the rate has (this is its newest, the one in force). */
/** `level` is 0 for the sheet's own rate, or the place in the order the sheet falls back on of the sheet the rate is from: its parents (up to three levels), then for a clone the sheet it was cloned from and its parents, and so on. */
/** `forwardSeq` is set on a forward-only rate (saved with a from-date on or after the sheet's today): it applies only to
 *  claims whose `addedSeq` is greater (added after it was saved); null or absent: it applies to every claim. */
export type Rate = { grade: Grade; rate: string; from: string | null; to: string | null; level?: number; version?: number; forwardSeq?: number | null };

/** Under ['sheet', id], so loading the sheet re-reads it from the store. */
export const ratesKey = (sheet: string) => ['sheet', sheet, 'rates'] as const;

/** The sheet's rates; a grade without one has no rate. */
export function useRates(sheet: string) {
  const live = useLiveReads();
  return useQuery({
    queryKey: liveKey(ratesKey(sheet), live),
    queryFn: () => getJson<Rate[]>(`/api/sheets/${encodeURIComponent(sheet)}/rates`, live),
  });
}

/** A grade's rate in force on a date (YYYY-MM-DD): the one whose from-date is the latest on or
 *  before it, a rate with no from-date applying from the beginning; undefined when none applies, or
 *  that rate's to-date is before the date. */
/** With `addedSeq` (a claim's place in the order claims are added), a forward-only rate saved after that claim was
 *  added is passed over; without it, every rate counts (the rate in force). */
export function rateOn(rates: Rate[] | undefined, grade: Grade, date: string | undefined, addedSeq?: number): string | undefined {
  if (date === undefined) return undefined;
  // the sheet's own rate first; when it has none in force, its parent's, then the parent's parent, and so on
  const applying = (rates ?? []).filter((r) => addedSeq === undefined || r.forwardSeq == null || addedSeq > r.forwardSeq);
  const levels = [...new Set(applying.map((r) => r.level ?? 0))].sort((a, b) => a - b);
  for (const level of levels) {
    const found = rateAtLevel(applying.filter((r) => (r.level ?? 0) === level), grade, date);
    if (found !== undefined) return found;
  }
  return undefined;
}

/** A grade's rate in force on a date among the rates of one sheet. */
function rateAtLevel(rates: Rate[], grade: Grade, date: string): string | undefined {
  let best: Rate | undefined;
  for (const r of rates) {
    if (r.grade !== grade || (r.from !== null && r.from > date)) continue;
    if (best === undefined || (best.from ?? '') < (r.from ?? '')) best = r;
  }
  if (best?.to != null && best.to < date) return undefined;
  return best?.rate;
}

/** A percent the form accepts: 0.00 or more, up to two decimals. */
export const PERCENT = /^\d{1,5}(\.\d{1,2})?$/;

export const NA = 'n/a';

/** A two-decimal value (e.g. "10.25") in hundredths, exactly. */
export function hundredths(value: string): bigint {
  const v = value.trim();
  const neg = v.startsWith('-');
  const [whole, frac = ''] = (neg ? v.slice(1) : v).split('.');
  const h = BigInt(whole || '0') * 100n + BigInt((frac + '00').slice(0, 2));
  return neg ? -h : h;
}

/** Hundredths shown with two decimals. */
export function format(h: bigint): string {
  const sign = h < 0n ? '-' : '';
  const abs = h < 0n ? -h : h;
  return `${sign}${abs / 100n}.${(abs % 100n).toString().padStart(2, '0')}`;
}

/**
 * The due on an amount (in hundredths) at a rate: amount times rate divided by 100, rounded half
 * to even (banker's rounding) — or half up (away from zero) when `halfUp` — to two decimals; in
 * hundredths. Exact: worked in whole integers.
 */
export function dueOn(amount: bigint, rate: string, halfUp = false): bigint {
  const product = amount * hundredths(rate); // in 1/10000 of a hundredth
  const neg = product < 0n;
  const abs = neg ? -product : product;
  let q = abs / 10000n;
  const r = abs % 10000n;
  if (r > 5000n || (r === 5000n && (halfUp || q % 2n === 1n))) q += 1n;
  return neg ? -q : q;
}

/** Whether a claim's figure is fixed — by settling, or bound by its person's latest statement — rather than live. */
export function fixed(claim: { settledDue: string | null; stated: boolean; status?: string }): boolean {
  return claim.settledDue !== null || claim.stated;
}

/** Whether a claim keeps a fixed figure that is not n/a: settled at one, or bound to one by its person's statement. */
export function keepsFigure(claim: { settledDue: string | null; stated: boolean; statedDue: string | null; status?: string }): boolean {
  return claim.settledDue !== null || (claim.stated && claim.statedDue !== null);
}

/** What a claim's live figures are worked from: the sheet's late percent (two decimals), its terms (days) and its today
 *  (for the late charge), and its policy date (the sheet's today when blank): a claim whose rounding date is before it
 *  rounds half up, otherwise half to even. */
export type Late = { pct: OnDate; terms: number; today: string | undefined; policyDate?: string; grace?: Grace; rounding?: OnDate };

/** A grade's grace in days in force on a date (0: none): a claim is late only once its due-by plus the grace of its
 *  person's grade in force on its date is before the sheet's today. */
export type Grace = (grade: Grade, date: string) => number;

/** The days of grace a claim has: the grace, in force on its date, of its person's grade in force on that date. */
export function graceDays(claim: { date: string }, grade: GradeOn | undefined, grace: Grace | undefined): number {
  if (grade === undefined || grace === undefined) return 0;
  return grace(grade(claim.date), claim.date);
}

/** A dated setting's value (e.g. the floor, the late percent) in force on a date (YYYY-MM-DD). */
export type OnDate = (date: string) => string;

/** Whether a claim's live figures round half up: the rounding mode in force on its rounding date is half-up; with
 *  none in force, its rounding date (its own date, or for a correction the date of the
 *  claim it corrects) is before the sheet's policy date. */
export function roundsHalfUp(claim: { date: string; roundDate?: string }, late: Late | undefined): boolean {
  const on = claim.roundDate ?? claim.date;
  // a rounding mode in force on the rounding date decides, in place of the policy date
  const mode = late?.rounding?.(on);
  if (mode === 'half-up') return true;
  if (mode === 'half-even') return false;
  const policy = late?.policyDate ?? late?.today;
  if (policy === undefined) return false;
  return on < policy;
}

/** Whole days from one date (YYYY-MM-DD) to another, worked in UTC so no time zone shifts it. */
function daysBetween(from: string, to: string): number {
  const utc = (d: string) => {
    const [y, m, day] = d.split('-').map(Number);
    return Date.UTC(y, m - 1, day);
  };
  return Math.round((utc(to) - utc(from)) / 86_400_000);
}

/** A date (YYYY-MM-DD) plus whole days, worked in UTC. */
function addDays(date: string, days: number): string {
  const [y, m, d] = date.split('-').map(Number);
  return new Date(Date.UTC(y, m - 1, d + days)).toISOString().slice(0, 10);
}

/** An OPEN (or PENDING) claim's late charge in hundredths: for every full 30 days its due-by (fixed
 *  when it was created; else its date plus the terms) is before the sheet's today, the late percent in force on that boundary date (the due-by plus 30, 60, 90 ... days) of its figure plus the charges of the boundaries before it (compounding), rounded by the claim's policy rounding, the charges added up. It follows the sheet's today (a claim a
 *  statement binds shows the due it was bound to instead); 0 when not overdue. */
export function lateCharge(claim: { date: string; dueBy?: string; roundDate?: string; status?: string; amount?: string; deferred?: boolean; waived?: boolean }, figure: bigint, late: Late | undefined, grace = 0): bigint {
  if (late === undefined || late.today === undefined || !(claim.status === 'OPEN' || claim.status === 'PENDING')) return 0n;
  if (claim.deferred) return 0n; // a deferred claim is not overdue
  if (claim.waived) return 0n; // a waived claim bears no late charge
  if (claim.amount !== undefined && hundredths(claim.amount) < 0n) return 0n; // a correction has no late charge
  // the 30-day boundaries count from the due-by plus the claim's grace
  const dueBy = addDays(claim.dueBy ?? addDays(claim.date, late.terms), grace);
  const overdueDays = daysBetween(dueBy, late.today);
  const periods = overdueDays > 0 ? Math.floor(overdueDays / 30) : 0;
  const halfUp = roundsHalfUp(claim, late);
  // one charge per full 30 days overdue: the late percent in force on that boundary date of the figure, each rounded
  let total = 0n;
  for (let n = 1; n <= periods; n++) {
    const pct = late.pct(addDays(dueBy, 30 * n));
    if (hundredths(pct) === 0n) continue;
    total += dueOn(figure + total, pct, halfUp); // compounding: on the figure plus the charges before it
  }
  return total;
}

/** A claim's due in hundredths: the one fixed when it was settled (its late charge frozen in); else, while its
 *  person's latest statement binds it, the due it showed then (late charge included); otherwise the greater of the
 *  sheet's floor in force on the claim's date and its figure — its amount at the rate, in force on the claim's date, of its person's grade in force on the claim's
 *  date — plus its late charge worked out on that floored figure (when `late` is given); a correction takes neither floor nor charge. Undefined when no
 *  rate of the grade applies then (or the bound figure was n/a). */
export function claimDue(
  claim: { amount: string; date: string; dueBy?: string; roundDate?: string; status?: string; settledDue: string | null; stated: boolean; statedDue: string | null; deferred?: boolean; waived?: boolean; addedSeq?: number },
  grade: GradeOn | undefined,
  rates: Rate[] | undefined,
  floor: OnDate,
  late?: Late,
): bigint | undefined {
  if (claim.settledDue !== null) return hundredths(claim.settledDue);
  // bound by a statement: the due as shown then, late charge included (it no longer follows the sheet's today)
  if (claim.stated) return claim.statedDue === null ? undefined : hundredths(claim.statedDue);
  const figure = boundFigure(claim, grade, rates, roundsHalfUp(claim, late));
  if (figure === undefined) return undefined;
  if (hundredths(claim.amount) < 0n) return figure; // a correction has no floor and no late charge
  // the floor first, then the late charge worked out on the floored figure
  const least = hundredths(floor(claim.date));
  const floored = figure < least ? least : figure;
  return floored + lateCharge(claim, floored, late, graceDays(claim, grade, late?.grace));
}

/** The figure under a claim's due (which a statement binds): bound by its person's latest statement,
 *  else live: the rate figure alone (no floor). */
function boundFigure(
  claim: { amount: string; date: string; status?: string; stated: boolean; statedDue: string | null; addedSeq?: number },
  grade: GradeOn | undefined,
  rates: Rate[] | undefined,
  halfUp: boolean,
): bigint | undefined {
  if (claim.stated) return claim.statedDue === null ? undefined : hundredths(claim.statedDue);
  const rate = grade === undefined ? undefined : rateOn(rates, grade(claim.date), claim.date, claim.addedSeq);
  if (rate === undefined) return undefined;
  return dueOn(hundredths(claim.amount), rate, halfUp);
}
