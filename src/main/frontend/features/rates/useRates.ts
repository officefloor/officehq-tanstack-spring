import { useMutation, useQuery } from '@tanstack/react-query';
import { getJson, postJson, putJson } from '../../api/http';
import { queryClient } from '../../query/queryClient';
import type { Grade } from '../people/usePeople';
import { useSheetToday } from '../sheet/useSheet';
import { graceOn, settingOn, useSettings, type Settings } from '../access/useAccess';
import { isOpen, useClaims } from '../claims/useClaims';

/**
 * A grade's rate as the server reports it: a percent, always with two decimals, applying from its
 * from-date (yyyy-mm-dd; null when it applies from the beginning of time) through its to-date
 * (yyyy-mm-dd; null when it has none), and how many versions it has (the newest, this one, in force).
 */
export type Rate = {
  grade: Grade;
  rate: string;
  from: string | null;
  to: string | null;
  versions: number;
  /**
   * Forward-only (saved with a from-date on or after the sheet's today): the highest claim id there
   * was when it was saved; only claims added since (a higher id) take it. Null: every claim does.
   */
  forwardAfter?: number | null;
};
/** The rate form: a blank from-date sets the rate that applies from the beginning of time. */
export type RateInput = { grade: Grade; rate: string; from: string; to: string };

const ratesPath = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}/rates`;
const ratesKey = (sheetId: string) => ['sheet', sheetId, 'rates'];

/** The sheet's rates, one per grade that has one, under ['sheet', id, 'rates']. */
/** The sheet's rates, under ['sheet', id, 'rates']. */
export const ratesQuery = (sheetId: string) => ({
  queryKey: ratesKey(sheetId),
  queryFn: () => getJson<Rate[]>(ratesPath(sheetId)),
});

export function useRates(sheetId: string) {
  return useQuery(ratesQuery(sheetId));
}

/**
 * The rates of the sheet's parent, its parent's parent and so on (up to three levels up), then —
 * for a cloned sheet — of the sheet it was cloned from and that sheet's parents and source, nearest
 * first, under ['sheet', id, 'rates', 'inherited'] (re-read with the sheet's rates).
 */
export function useInheritedRates(sheetId: string) {
  return useQuery({
    queryKey: [...ratesKey(sheetId), 'inherited'],
    queryFn: () => getJson<Rate[][]>(`${ratesPath(sheetId)}/inherited`),
  });
}

/**
 * The grade's rate in force on a date: the one whose from-date is the latest on or before it, a
 * rate with no from-date applying from the beginning of time; undefined when none applies, or when
 * that rate's to-date is before the date (an earlier rate does not take over again).
 */
export function rateInForce(rates: Rate[], grade: string, date: string, claimId?: number): Rate | undefined {
  let best: Rate | undefined;
  for (const r of rates) {
    if (r.grade !== grade || (r.from !== null && r.from > date)) continue;
    // a forward-only rate does not apply to a claim already on the sheet when it was saved
    if (claimId !== undefined && r.forwardAfter != null && claimId <= r.forwardAfter) continue;
    if (best === undefined || (best.from ?? '') < (r.from ?? '')) best = r;
  }
  return best !== undefined && best.to !== null && best.to < date ? undefined : best;
}

/**
 * The rate (a two-decimal percent) for a grade in force on a date — the sheet's today when none
 * is given — or null when no rate applies then. With none of its own in force then, the sheet
 * takes its parent's rate for the grade and date, then the parent's parent's, up to three levels up,
 * then (a cloned sheet) the rate of the sheet it was cloned from, and so on up its parents and source.
 * Given a claim (by id), forward-only rates saved after the claim was added are left out.
 */
export function useRateOf(sheetId: string): (grade: string, date?: string, claimId?: number) => string | null {
  const rates = useRates(sheetId).data ?? [];
  const inherited = useInheritedRates(sheetId).data ?? [];
  const today = useSheetToday(sheetId);
  return (grade, date, claimId) => {
    const on = date ?? today;
    for (const level of [rates, ...inherited]) {
      const found = rateInForce(level, grade, on, claimId);
      if (found !== undefined) return found.rate;
    }
    return null;
  };
}

/** Set a grade's rate from a from-date: a new version of the one it had for that from-date, if any. */
export function useSetRate(sheetId: string) {
  return useMutation({
    mutationFn: (input: RateInput) => putJson<Rate>(ratesPath(sheetId), input),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ratesKey(sheetId) });
    },
  });
}

/** A steward withdraws a rate (grade and from-date, null: the one with none): its newest version goes. */
export function useWithdrawRate(sheetId: string) {
  return useMutation({
    mutationFn: (input: { grade: Grade; from: string | null }) =>
      postJson<void>(`${ratesPath(sheetId)}/withdraw`, { grade: input.grade, from: input.from ?? '' }),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: ratesKey(sheetId) });
    },
  });
}

/** A two-decimal number (an amount or a percent) as a whole number of hundredths. */
export function hundredths(value: string): bigint {
  const negative = value.trim().startsWith('-');
  const [whole, frac = ''] = value.trim().replace(/^[-+]/, '').split('.');
  const h = BigInt(whole || '0') * 100n + BigInt(frac.padEnd(2, '0').slice(0, 2) || '0');
  return negative ? -h : h;
}

/** Hundredths shown with two decimals. */
export function money(h: bigint): string {
  const abs = h < 0n ? -h : h;
  return `${h < 0n ? '-' : ''}${abs / 100n}.${String(abs % 100n).padStart(2, '0')}`;
}

/**
 * A sheet total of the people's figures: their sum, leaving out the single highest and the single
 * lowest figure when there are three or more.
 */
export function trimmedSum(figures: bigint[]): bigint {
  const sum = figures.reduce((a, b) => a + b, 0n);
  if (figures.length < 3) return sum;
  const max = figures.reduce((a, b) => (b > a ? b : a));
  const min = figures.reduce((a, b) => (b < a ? b : a));
  return sum - max - min;
}

/**
 * The due on an amount at a percent rate: amount × rate / 100, rounded to two decimals, in
 * hundredths — half to even (1.025 → 1.02, 1.035 → 1.04), or half up (away from zero: 1.025 → 1.03)
 * when `halfUp`. Worked in whole numbers: amount and rate are each in
 * hundredths, so their product divided by 100 (the percent) and by 100 (the rate's hundredths)
 * is the due in hundredths.
 */
export function dueOf(amount: string, rate: string, halfUp = false): bigint {
  return percentOf(hundredths(amount), hundredths(rate), halfUp);
}

/**
 * A percent (in hundredths) of a figure (in hundredths), rounded half to even (half up, away from
 * zero, when `halfUp`) to hundredths: their product divided by 100 (the percent) and by 100 (the percent's hundredths).
 */
function percentOf(figure: bigint, pct: bigint, halfUp: boolean): bigint {
  const product = figure * pct;
  const sign = product < 0n ? -1n : 1n;
  const abs = product * sign;
  const q = abs / 10000n;
  const r = abs % 10000n;
  const up = r > 5000n || (r === 5000n && (halfUp || q % 2n === 1n));
  return sign * (up ? q + 1n : q);
}

/** The whole days from one yyyy-MM-dd date to a later one (negative when it is earlier). */
export function daysBetween(from: string, to: string): number {
  const utc = (d: string) => {
    const [y, m, day] = d.split('-').map(Number);
    return Date.UTC(y, m - 1, day);
  };
  return Math.round((utc(to) - utc(from)) / 86_400_000);
}

/** The yyyy-MM-dd date some whole days after another. */
export function plusDays(date: string, days: number): string {
  const [y, m, d] = date.split('-').map(Number);
  return new Date(Date.UTC(y, m - 1, d + days)).toISOString().slice(0, 10);
}

/**
 * A claim's late charge in hundredths (counted from its due-by plus `grace`, the grace days of its
 * grade on its date): for an OPEN or PENDING claim overdue on the sheet's today (its due-by,
 * fixed when it was created, before today), for every full 30 days it is overdue the late percent
 * (hundredths) in force on that boundary date (the due-by plus 30, 60, 90 ... days, as `latePctOn`
 * says) of its figure plus the charges of the boundaries before it (compounding), each rounded like a due, added up (a boundary at 0.00 adds nothing); 0 otherwise.
 * It follows the sheet's today until a statement binds it into the claim's figure; settling freezes it into the settled due.
 * A claim whose late charge a steward waived has none.
 */
export function lateCharge(
  claim: { status: string; dueBy: string; amount: string; waived?: boolean },
  figure: bigint,
  latePctOn: (date: string) => bigint,
  today: string,
  halfUp = false,
  grace = 0,
): bigint {
  // a correction (a negative amount) has no late charge
  if (!isOpen(claim) || today === '' || claim.amount.trim().startsWith('-') || claim.waived) return 0n;
  // the 30-day boundaries count from the due-by plus the grace days of the claim's grade
  const from = plusDays(claim.dueBy, grace);
  const days = daysBetween(from, today);
  const periods = days > 0 ? Math.floor(days / 30) : 0;
  let sum = 0n;
  for (let k = 1; k <= periods; k++) {
    const pct = latePctOn(plusDays(from, 30 * k));
    // compounding: each boundary's charge is on the figure plus the charges before it
    if (pct !== 0n) sum += percentOf(figure + sum, pct, halfUp);
  }
  return sum;
}

/**
 * The date a claim's overdue counts from, given its person's grade on its date: its due-by plus the
 * grace days that grade has in force on the claim's date (the due-by itself with none). The claim is
 * overdue once this is before the sheet's today.
 */
export function useOverdueFrom(sheetId: string): (claim: { date: string; dueBy: string }, grade: string) => string {
  const settings = useSettings(sheetId).data;
  return (claim, grade) => plusDays(claim.dueBy, graceOn(settings, grade, claim.date));
}

/** A claim's figures as the server keeps them. */
type DueClaim = { amount: string; status: string; settledDue: string | null; stated: boolean; statedDue: string | null };

/**
 * A claim's figure in hundredths: a settled claim's is the due fixed when it was settled; else a
 * claim bound by its person's last statement (PENDING like any other) shows the figure, late charge included, it was bound to
 * (null: n/a then); any other claim's (and a settled one's whose grade had no rate then, so nothing
 * was fixed) is live, its amount at the rate given — null, n/a, with no rate. No floor: the floor
 * is applied before the late charge (see {@link useClaimDue}).
 */
export function claimDue(claim: DueClaim, rate: string | null, halfUp = false): bigint | null {
  if (keepsSettledDue(claim)) return hundredths(claim.settledDue);
  if (boundNow(claim)) return claim.statedDue === null ? null : hundredths(claim.statedDue);
  if (rate === null) return null;
  return dueOf(claim.amount, rate, halfUp);
}

/** A claim as its rounding needs it: its date, and for a correction its person and the number it corrects. */
type RoundedClaim = { date: string; personId?: number; corrects?: string | null };

/**
 * Whether the claim's live figures round half up: by the rounding mode in force on its date (in
 * `settings`) when one is; else it is dated before the sheet's policy date (its
 * today when blank); else they round half to even. A correction rounds by the date of the claim it
 * corrects (`corrected`, when known).
 */
export function roundsHalfUp(claim: RoundedClaim, policyDate: string, corrected?: string, settings?: Settings): boolean {
  const date = claim.corrects != null && corrected !== undefined ? corrected : claim.date;
  // a rounding mode in force on the date wins over the policy date
  const mode = settingOn(settings, 'rounding', date, null)?.trim();
  if (mode === 'half-up') return true;
  if (mode === 'half-even') return false;
  return policyDate !== '' && date < policyDate;
}

/**
 * A claim's due as its row shows it, given its person's grade: a settled claim's fixed due; else the
 * figure a statement bound it to; else the greater of the floor in force on its date and its figure
 * (as {@link claimDue}, at the rate in force on its date) plus its {@link lateCharge} (on that floored
 * figure, at the late percent in force on each 30-day boundary) on the sheet's today, each rounded as
 * {@link roundsHalfUp} says (a correction has no floor); null (n/a) when it has no figure.
 */
export function useClaimDue(
  sheetId: string,
): (
  claim: DueClaim & RoundedClaim & { dueBy: string; id?: number; waived?: boolean },
  grade: string,
  rateFor?: (grade: string, date: string) => string | null,
) => bigint | null {
  const rateOf = useRateOf(sheetId);
  const settings = useSettings(sheetId).data;
  const today = useSheetToday(sheetId);
  const claims = useClaims(sheetId).data ?? [];
  const policyDate = settings?.policyDate ?? today;
  const correctedDate = (claim: RoundedClaim) =>
    claim.corrects == null
      ? undefined
      : claims.find((c) => c.personId === claim.personId && c.number === claim.corrects)?.date;
  // `rateFor` replaces the sheet's rates (a preview of a rate not yet set)
  return (claim, grade, rateFor) => {
    // the floor in force on the claim's date; the late percent in force on each 30-day boundary
    const floorH = hundredths(settingOn(settings, 'floor', claim.date, '1.00') ?? '1.00');
    const latePctOn = (date: string) => hundredths(settingOn(settings, 'late-pct', date, '0.00') ?? '0.00');
    const halfUp = roundsHalfUp(claim, policyDate, correctedDate(claim), settings);
    const figure = claimDue(claim, (rateFor ?? ((g: string, d: string) => rateOf(g, d, claim.id)))(grade, claim.date), halfUp);
    if (figure === null) return null;
    if (keepsSettledDue(claim)) return figure;
    // the floor is applied before the late charge; a correction (a negative amount) has no floor
    const base = hundredths(claim.amount) < 0n || figure >= floorH ? figure : floorH;
    // a figure a statement bound already holds its floor and late charge: it no longer follows today
    if (boundNow(claim)) return base;
    return base + lateCharge(claim, base, latePctOn, today, halfUp, graceOn(settings, grade, claim.date));
  };
}

/**
 * Whether the claim shows the due fixed when it was settled: it is SETTLED, or a settled claim since
 * voided (its frozen figure kept, though it counts in no total).
 */
export function keepsSettledDue(claim: DueClaim): claim is DueClaim & { settledDue: string } {
  return claim.settledDue !== null && (claim.status === 'SETTLED' || claim.status === 'VOID');
}

/** Whether the figure the last statement bound the claim to holds: it is bound (PENDING like any other). */
export function boundNow(claim: DueClaim): boolean {
  return claim.stated;
}

/** Whether the claim keeps a figure of its own (settled, or bound by a statement), whatever the rates do. */
export function keepsFigure(claim: DueClaim): boolean {
  return (keepsSettledDue(claim)) || (boundNow(claim) && claim.statedDue !== null);
}
