import { queryOptions, useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import type { Claim } from '../claims/claims';
import { boundByStatement } from '../claims/claims';
import { gradeOn } from '../people/people';
import type { Person } from '../people/people';
import { useSettings, valueOn } from '../roles/roles';
import { personCutTotal, usePools } from '../pools/pools';

/** A sheet's rate for one grade; `rate` is a percent string with exactly two decimals, in force from
 *  `from` (yyyy-mm-dd), or from the beginning of time when `from` is null, through `to` (inclusive),
 *  or with no end when `to` is null. `version` counts the values it has had for its grade and from-date;
 *  `rate` is the newest, the one in force. */
export type Rate = { grade: string; from: string | null; to: string | null; rate: string; version: number;
  /** Set when the rate is forward-only (saved with a from-date on or after the sheet's today): it
   *  applies only to claims added after this stamp (see `Claim.added`). Null: it applies to every claim. */
  after?: number | null;
  /** The rate's older versions, newest first: a claim the rate does not apply to takes the newest
   *  older version that does. */
  older?: { to: string | null; rate: string; after: number | null }[] };

/** Whether a claim added at `added` (null: before every stamp) comes after a forward-only stamp
 *  (null: the rate applies to every claim). */
const addedAfter = (added: number | null, after: number | null | undefined): boolean =>
  after == null || (added !== null && added > after);

/** A rate as it applies to a claim added at `added`: the rate itself when it applies, else its
 *  newest older version that does, else none (the claim keeps to the other rates). */
function forClaim(r: Rate, added: number | null): Rate | undefined {
  if (addedAfter(added, r.after)) return r;
  const v = (r.older ?? []).find((o) => addedAfter(added, o.after));
  return v === undefined ? undefined : { ...r, to: v.to, rate: v.rate, after: v.after, older: [] };
}

/** The claim a rate is looked up for, when it is: only its added stamp matters. */
export type ForClaim = { added: number | null };

/** The query key for the sheet's rates; loading the sheet resets everything under ['sheet', id]. */
export const ratesKey = (sheetId: string) => ['sheet', sheetId, 'rates'] as const;

/** The query for the sheet's rates, by grade then from-date (from the start first). */
export const ratesQuery = (sheetId: string) =>
  queryOptions({
    queryKey: ratesKey(sheetId),
    queryFn: () => getJson<Rate[]>(`/api/sheets/${encodeURIComponent(sheetId)}/rates`),
  });

/** The sheet's rates, by grade then from-date (from the start first). */
export function useRates(sheetId: string) {
  return useQuery(ratesQuery(sheetId));
}

/** The query key for the rates of the sheet's ancestors; under the rates key, so it is re-read with them. */
export const ancestorRatesKey = (sheetId: string) => [...ratesKey(sheetId), 'ancestors'] as const;

/** The rates of the sheet's ancestors, nearest first (the parent, its parent, up to three levels up). */
export function useAncestorRates(sheetId: string) {
  return useQuery({
    queryKey: ancestorRatesKey(sheetId),
    queryFn: () => getJson<Rate[][]>(`/api/sheets/${encodeURIComponent(sheetId)}/rates/ancestors`),
  });
}

/** A grade's rate in force on a day on the sheet, else on the nearest ancestor that has one. */
export function rateOnChain(chain: Rate[][], grade: string, day: string, claim?: ForClaim): string | undefined {
  for (const rates of chain) {
    const r = rateOn(rates, grade, day, claim);
    if (r !== undefined) return r;
  }
  return undefined;
}

/** The sheet's rates, then its ancestors', as a chain for {@link rateOnChain}. */
export function useRateChain(sheetId: string): Rate[][] {
  const own = useRates(sheetId).data ?? [];
  const ancestors = useAncestorRates(sheetId).data ?? [];
  return [own, ...ancestors];
}

/** Looks up a grade's rate in force on a day (yyyy-mm-dd); undefined when none applies. Given the
 *  claim it is for, forward-only rates saved after the claim was added are left out. */
export type RateOn = (grade: string, day: string, claim?: ForClaim) => string | undefined;

/** The grade's rate in force on a day: the one with the latest from-date on or before it, a rate
 *  with no from-date applying from the beginning of time; none when that rate's to-date is before
 *  the day (an earlier rate does not take over). */
export function rateOn(rates: Rate[], grade: string, day: string, claim?: ForClaim): string | undefined {
  // yyyy-mm-dd compares as text; no from-date ('') sorts before every date.
  let best: Rate | undefined;
  for (const stored of rates) {
    const r = claim === undefined ? stored : forClaim(stored, claim.added);
    if (r === undefined) continue;
    if (r.grade !== grade || (r.from ?? '') > day) continue;
    if (best === undefined || (r.from ?? '') > (best.from ?? '')) best = r;
  }
  if (best?.to != null && best.to < day) return undefined;
  return best?.rate;
}

/** The sheet's rates as a lookup of each grade's rate in force on a day. */
export function useRateOn(sheetId: string): RateOn {
  const chain = useRateChain(sheetId);
  return (grade, day, claim) => rateOnChain(chain, grade, day, claim);
}

/** A percent as entered: 0 or more, with up to two decimals. */
export const PCT = /^\d+(\.\d{1,2})?$/;

export const NA = 'n/a';

/** A two-decimal string as a whole number of hundredths. */
export function hundredths(v: string): bigint {
  const negative = v.trim().startsWith('-');
  const [whole, frac = ''] = v.trim().replace(/^[-+]/, '').split('.');
  const n = BigInt(whole || '0') * 100n + BigInt((frac + '00').slice(0, 2));
  return negative ? -n : n;
}

/** A whole number of hundredths shown with two decimals. */
export function showHundredths(n: bigint): string {
  const a = n < 0n ? -n : n;
  return `${n < 0n ? '-' : ''}${a / 100n}.${(a % 100n).toString().padStart(2, '0')}`;
}

/** A product in 1/10000 units back to hundredths, rounded half to even (symmetric about zero). */
export function roundHalfEven(product: bigint): bigint {
  const a = product < 0n ? -product : product;
  const q = a / 10000n;
  const r = a % 10000n;
  const rounded = r > 5000n || (r === 5000n && q % 2n === 1n) ? q + 1n : q;
  return product < 0n ? -rounded : rounded;
}

/** A product in 1/10000 units back to hundredths, rounded half up (away from zero, symmetric). */
export function roundHalfUp(product: bigint): bigint {
  const a = product < 0n ? -product : product;
  const q = a / 10000n;
  const rounded = a % 10000n >= 5000n ? q + 1n : q;
  return product < 0n ? -rounded : rounded;
}

/** How a claim's live figures round: half up, or half to even. */
export type Rounding = 'up' | 'even';

/** A product in 1/10000 units back to hundredths, rounded the given way. */
export const roundBy = (product: bigint, rounding: Rounding): bigint =>
  rounding === 'up' ? roundHalfUp(product) : roundHalfEven(product);

/** How a claim rounding by a day rounds against the policy date in force (yyyy-mm-dd): half up
 *  when the day is before it, else half to even. */
export const roundingOn = (day: string, policyDate: string): Rounding =>
  policyDate !== '' && day < policyDate ? 'up' : 'even';

/** The rounding each claim's live figures take. */
export type RoundsBy = (claim: Claim) => Rounding;

/**
 * An amount times a percent, divided by 100, in hundredths, rounded the given way (half to even by
 * default: 1.025 → 1.02, 1.035 → 1.04; half up: 1.025 → 1.03; a negative amount rounds the same way
 * about zero). Null when there is no rate.
 */
export function due(amount: string, rate: string | undefined, rounding: Rounding = 'even'): bigint | null {
  if (rate === undefined) return null;
  // hundredths × hundredths = 1/10000 units; /100 for the percent; back to hundredths: /10000 more
  return roundBy(hundredths(amount) * hundredths(rate), rounding);
}


/** The floor every live due starts at on a new sheet: 1.00, in hundredths. */
export const DEFAULT_FLOOR = 100n;

/** The floor in force on a day (a claim's date), in hundredths. */
export type FloorOn = (day: string) => bigint;

/** The sheet's floor in hundredths on a claim's date: a claim's live due is at least the floor in
 *  force on its date (the latest from-date on or before it, else 1.00). */
export function useFloor(sheetId: string): FloorOn {
  const settings = useSettings(sheetId).data;
  return (day) => {
    const floor = valueOn(settings, 'floor', day, null);
    return floor === null ? DEFAULT_FLOOR : hundredths(floor);
  };
}

/** Each person's cap in hundredths (by their id), or null for no cap: the sheet's cap in force on
 *  `day` (the date of the person's latest claim that counts; null or left out: the sheet's today)
 *  less the person's cut total, not below 0.00. A person's due-total is at most it. */
export type Cap = (personId: number, day?: string | null) => bigint | null;

/** The sheet's cap as it holds each person ({@link Cap}). */
export function useCap(sheetId: string): Cap {
  const settings = useSettings(sheetId).data;
  const pools = usePools(sheetId).data ?? [];
  return (personId: number, day?: string | null) => {
    const cap = day == null ? settings?.cap : valueOn(settings, 'cap', day, null);
    const sheetCap = cap === undefined || cap === null ? null : hundredths(cap);
    if (sheetCap === null) return null;
    const left = sheetCap - personCutTotal(personId, pools);
    return left > 0n ? left : 0n;
  };
}

/** A due-total held to the cap; n/a (null) is not capped. */
export const capped = (sum: bigint | null, cap: bigint | null): bigint | null =>
  sum === null || cap === null || sum <= cap ? sum : cap;

/** A live figure raised to the floor in force on the claim's date (before its late charge);
 *  null (no rate) stays null. A correction (a negative amount) has no floor. */
export function floored(claim: Claim, d: bigint | null, floor: FloorOn): bigint | null {
  if (d === null || hundredths(claim.amount) < 0n) return d;
  const f = floor(claim.date);
  return d >= f ? d : f;
}

/** A due shown on screen: two decimals, or n/a when there is no rate. */
export const showDue = (d: bigint | null): string => (d === null ? NA : showHundredths(d));

/** A due figure as a whole number of hundredths, or null for none. */
export const figureOf = (v: string | null): bigint | null => (v === null ? null : hundredths(v));

/** A claim's figure: the due fixed when it was settled, else the rate figure its person's last
 *  statement bound it to, else its amount times its person's grade rate in force on the claim's
 *  date (n/a when no rate applies), rounded as `roundsBy` gives for the claim. The late charge and
 *  then the floor go on top of a figure that is not settled (see `withLate`). */
export function claimDue(claim: Claim, person: Person, rate: RateOn, roundsBy: RoundsBy): bigint | null {
  if (claim.settledDue !== null) return hundredths(claim.settledDue);
  if (boundByStatement(claim)) return figureOf(claim.statedDue);
  return due(claim.amount, rate(gradeOn(person, claim.date), claim.date, claim), roundsBy(claim));
}


/** A counting claim's figure in a total: a settled claim's frozen figure, else the rate figure its
 *  person's last statement bound it to, else its rate figure (a claim settled with no figure is
 *  live); null when it has none. The late charge and then the floor go on top (see `withLate`). */
export function countingFigure(claim: Claim, person: Person, rate: RateOn, roundsBy: RoundsBy): bigint | null {
  return claimDue(claim, person, rate, roundsBy);
}

/** A sheet total of the people's figures: with three or more figures, the single highest and the
 *  single lowest are left out. */
export function trimmedSum(figures: bigint[]): bigint {
  const sum = figures.reduce((acc, f) => acc + f, 0n);
  if (figures.length < 3) return sum;
  const max = figures.reduce((a, b) => (b > a ? b : a));
  const min = figures.reduce((a, b) => (b < a ? b : a));
  return sum - max - min;
}
