import { useLiveReads } from '../../api/liveReads';
import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import type { Grade } from '../people/usePeople';

/**
 * One of a grade's rates on the sheet: a percent as a two-decimal string ("12.50"), in force from
 * its from-date (yyyy-mm-dd; null: from the beginning of time) until the grade's next rate, and no
 * further than its to-date (null: no end), both days included.
 */
export type Rate = {
  grade: Grade; from: string | null; to: string | null; pct: string;
  /** Whose rate it is: 0 the sheet's own, 1 its parent's, 2 the parent's parent's, 3 the next one up. */
  level: number;
  /** How many versions the rate has: 1 for the first, one more each time it is set again (the newest, shown, is in force). */
  version: number;
  /**
   * When the version in force was saved forward-only (with a from-date on or after the sheet's
   * today): the claim number it was saved after; it applies only to claims added after it (a larger
   * `addedSeq`). Null: it applies to every claim.
   */
  forwardAfter?: number | null;
  /** Its older versions, newest first. */
  older?: RateVersion[];
};

/** An older version of a rate: its to-date, percent, and `forwardAfter` (see {@link Rate}). */
export type RateVersion = { to: string | null; pct: string; forwardAfter: number | null };

export const ratesKey = (sheetId: string) => ['sheet', sheetId, 'rates'] as const;

/**
 * The sheet's own rates (level 0), then its parent's (level 1) and so on up to three levels up,
 * then (for a clone) its source's and that sheet's parents' and source's, as the next levels,
 * each sheet's by grade then from-date (the one with none first).
 */
export function useRates(sheetId: string) {
  const { live, suffix } = useLiveReads();
  return useQuery({
    queryKey: [...ratesKey(sheetId), ...suffix],
    queryFn: () => getJson<Rate[]>(`/api/sheets/${encodeURIComponent(sheetId)}/rates`, { live }),
  });
}

/**
 * The grade's rate in force on a date (yyyy-mm-dd): the sheet's own ({@link levelRateOn} at level
 * 0); when it has none, its parent's for that grade and date, then the parent's parent's, up to
 * three levels up, then the clone source's (and so on: each further level in turn). Undefined when none applies, or when the date is not known yet.
 */
export function rateOn(rates: Rate[] | undefined, grade: Grade, date: string | undefined): string | undefined {
  if (rates === undefined || date === undefined) return undefined;
  const levels = [...new Set(rates.map((r) => r.level ?? 0))].sort((a, b) => a - b);
  for (const level of levels) {
    const pct = levelRateOn(rates, level, grade, date);
    if (pct !== undefined) return pct;
  }
  return undefined;
}

/**
 * One level's rate for the grade in force on a date: the one with the latest from-date on or
 * before it, else the one with no from-date; undefined when none applies or when that rate's
 * to-date is before the date.
 */
function levelRateOn(rates: Rate[], level: number, grade: Grade, date: string): string | undefined {
  let best: Rate | undefined;
  for (const r of rates) {
    if ((r.level ?? 0) !== level || r.grade !== grade || (r.from !== null && r.from > date)) continue;
    if (best === undefined || (best.from ?? '') < (r.from ?? '')) best = r;
  }
  if (best === undefined || (best.to !== null && best.to < date)) return undefined;
  return best.pct;
}

/** Whether a version saved with `forwardAfter` applies to a claim added under `addedSeq`. */
function appliesToClaim(forwardAfter: number | null | undefined, addedSeq: number | null | undefined): boolean {
  return forwardAfter == null || addedSeq == null || addedSeq > forwardAfter;
}

/**
 * The grade's rate for a claim dated `date` and added under `addedSeq`: as {@link rateOn}, but a
 * forward-only version saved after the claim was added is passed over for the version before it,
 * and a rate with no version that applies to the claim for the grade's rate with the next-latest
 * from-date. The rates panel and calendar show {@link rateOn}, which does not regard this.
 */
export function rateForClaim(rates: Rate[] | undefined, grade: Grade, date: string | undefined,
                             addedSeq: number | null | undefined): string | undefined {
  if (rates === undefined || date === undefined) return undefined;
  const levels = [...new Set(rates.map((r) => r.level ?? 0))].sort((a, b) => a - b);
  for (const level of levels) {
    const candidates = rates
      .filter((r) => (r.level ?? 0) === level && r.grade === grade && (r.from === null || r.from <= date))
      .sort((a, b) => ((b.from ?? '') < (a.from ?? '') ? -1 : (b.from ?? '') > (a.from ?? '') ? 1 : 0));
    const pct = levelRateForClaim(candidates, date, addedSeq);
    if (pct !== undefined) return pct;
  }
  return undefined;
}

function levelRateForClaim(candidates: Rate[], date: string, addedSeq: number | null | undefined): string | undefined {
  for (const r of candidates) {
    const versions: { to: string | null; pct: string; forwardAfter?: number | null }[] = [r, ...(r.older ?? [])];
    const v = versions.find((x) => appliesToClaim(x.forwardAfter, addedSeq));
    if (v !== undefined) return v.to !== null && v.to < date ? undefined : v.pct;
  }
  return undefined;
}

/** A two-decimal string in whole hundredths, exact. */
export function hundredths(value: string): bigint {
  const trimmed = value.trim();
  const neg = trimmed.startsWith('-');
  const [whole, frac = ''] = (neg ? trimmed.slice(1) : trimmed).split('.');
  const n = BigInt(whole || '0') * 100n + BigInt((frac + '00').slice(0, 2));
  return neg ? -n : n;
}

/** Whole hundredths shown with two decimals. */
export function showHundredths(n: bigint): string {
  const sign = n < 0n ? '-' : '';
  const abs = n < 0n ? -n : n;
  return `${sign}${abs / 100n}.${String(abs % 100n).padStart(2, '0')}`;
}

/**
 * How a figure rounds a half: 'even' to the even hundredth (1.025 to 1.02, 1.035 to 1.04), 'up'
 * away from zero (1.025 to 1.03).
 */
export type HalfRounding = 'even' | 'up';

/**
 * An amount (in hundredths) times a rate (percent, in hundredths), divided by 100, rounded to the
 * hundredth, a half as `half` says (half to even unless told otherwise).
 */
export function dueOf(amount: bigint, pct: bigint, half: HalfRounding = 'even'): bigint {
  const exact = amount * pct;              // in units of 1/10000 of a hundredth
  const neg = exact < 0n;
  const abs = neg ? -exact : exact;
  let rounded = abs / 10000n;
  const rest = abs % 10000n;
  if (rest > 5000n || (rest === 5000n && (half === 'up' || rounded % 2n === 1n))) rounded += 1n;
  return neg ? -rounded : rounded;
}

/** The live due (in hundredths) on an amount at a rate: at least the sheet's floor. */
export function liveDueOf(amount: bigint, pct: bigint, floor: bigint, half: HalfRounding = 'even'): bigint {
  const d = dueOf(amount, pct, half);
  return d < floor ? floor : d;
}

/**
 * The live due on an amount at a grade's rate, at least the floor (hundredths), shown with two
 * decimals, or "n/a" with no rate.
 */
export function due(amount: string, pct: string | undefined, floor: bigint): string {
  return pct === undefined ? 'n/a' : showHundredths(liveDueOf(hundredths(amount), hundredths(pct), floor));
}

