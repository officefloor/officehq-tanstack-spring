import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useSubmitMutation } from '../../api/useSubmitMutation';
import { getJson, postJson, putJson } from '../../api/http';
import { useCurrentUser } from '../session/session';

/** A grade's rate: a percent with two decimals ("12.50"), from a date (YYYY-MM-DD; null when it
 *  applies from the beginning of time) through a date (null when it has no end). */
export type Rate = { grade: string; pct: string; from: string | null; to: string | null;
  /** 0 for the sheet's own rate; else how many levels up the ancestor sheet it falls back to is
   *  (1: the parent). Absent: 0. */
  level?: number;
  /** The rate's version count: the number of its newest version, the one shown and in force. */
  version: number;
  /** Set for a forward-only rate (saved with a from-date on or after the sheet's today): it applies
   *  only to claims whose `addedMark` is above it. Null or absent: it applies to every claim. */
  forwardAfter?: number | null };
/** A rate as entered: the from-date blank for one from the beginning of time, the to-date blank for
 *  one with no end. */
export type RateFields = { grade: string; pct: string; from: string; to: string };

/** A rate as entered: a percent 0.00 or more, with up to two decimals. */
export const PCT = /^\d{1,5}(\.\d{1,2})?$/;

/** What a due shows when its grade has no rate. */
export const NA = 'n/a';

const ratesPath = (sheet: string) => `/api/sheets/${encodeURIComponent(sheet)}/rates`;

/** The sheet's rates, by grade. */
export function useRates(sheet: string) {
  return useQuery({
    queryKey: ['rates', sheet],
    queryFn: () => getJson<Rate[]>(ratesPath(sheet)),
  });
}

/** Set a grade's rate. */
export function useSetRate(sheet: string) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: ({ grade, pct, from, to }: RateFields) =>
      putJson<Rate>(`${ratesPath(sheet)}/${grade}`, { user, pct, from, to }),
    onSuccess: () => client.invalidateQueries({ queryKey: ['rates', sheet] }),
  });
}

/** Withdraw the newest version of a grade's rate from a date (null: from the start); a steward only. */
export function useWithdrawRate(sheet: string) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: ({ grade, from }: { grade: string; from: string | null }) =>
      postJson<void>(`${ratesPath(sheet)}/${grade}/${from ?? 'start'}/withdraw`, { user }),
    onSuccess: () => client.invalidateQueries({ queryKey: ['rates', sheet] }),
  });
}

/** The rate (percent, two decimals) for a grade in force on a date (YYYY-MM-DD): the sheet's own,
 *  else (when the grade has none in force on the sheet then) the nearest ancestor sheet's in force
 *  then (see `level`). On each level, the one with the latest from-date on or before the date (a
 *  rate with no from-date applies from the beginning of time), unless its to-date is before the date.
 *  Undefined when no level has one in force; `ignoreEnd` then looks past to-dates, taking the nearest
 *  level's latest rate that applies by the date. For a claim (`addedMark` given), a forward-only rate
 *  saved after the claim was added is left out; without one (the rate in force) every rate counts. */
export function rateOf(rates: Rate[] | undefined, grade: string | undefined, date: string, ignoreEnd = false,
  addedMark?: number | null): string | undefined {
  const latest: (Rate | undefined)[] = [];
  for (const r of rates ?? []) {
    if (r.grade !== grade || (r.from !== null && r.from > date)) continue;
    if (!appliesToClaim(r, addedMark)) continue;
    const level = r.level ?? 0;
    const best = latest[level];
    if (best === undefined || (best.from ?? '') < (r.from ?? '')) latest[level] = r;
  }
  for (const best of latest) {
    if (best !== undefined && (best.to == null || best.to >= date)) return best.pct;
  }
  if (!ignoreEnd) return undefined;
  return latest.find((best) => best !== undefined)?.pct;
}

/** Whether a rate applies to a claim with this added mark: every claim unless it is forward-only, else
 *  only those added after it was saved. No mark (no claim in view): it applies. */
export function appliesToClaim(r: Rate, addedMark?: number | null): boolean {
  return r.forwardAfter == null || addedMark == null || addedMark > r.forwardAfter;
}

/** A decimal of two places ("13.50", "-0.30") as an exact whole number of hundredths. */
export function hundredths(value: string): bigint {
  const negative = value.trim().startsWith('-');
  const [whole, frac = ''] = value.trim().replace(/^[-+]/, '').split('.');
  const n = BigInt(whole || '0') * 100n + BigInt((frac + '00').slice(0, 2));
  return negative ? -n : n;
}

/** Hundredths as a decimal of two places ("-0.30" for -30). */
export function fromHundredths(n: bigint): string {
  const sign = n < 0n ? '-' : '';
  const a = n < 0n ? -n : n;
  return `${sign}${a / 100n}.${String(a % 100n).padStart(2, '0')}`;
}

/** An amount (in hundredths) times a percent rate, divided by 100, rounded to two decimals — half
 *  up when `halfUp`, else half to even; in hundredths. The rate is 0 or more; a negative amount (a
 *  correction) rounds the same way as its positive counterpart, then takes its sign. */
export function dueOf(amount: bigint, pct: string, halfUp = false): bigint {
  if (amount < 0n) return -dueOf(-amount, pct, halfUp);
  const exact = amount * hundredths(pct);
  const q = exact / 10000n;
  const r = exact % 10000n;
  return r > 5000n || (r === 5000n && (halfUp || q % 2n === 1n)) ? q + 1n : q;
}

/** The live due on an amount (in hundredths) at a rate, but at least the sheet's floor (two
 *  decimals; none while not known); in hundredths. A negative amount (a correction) has no floor. */
export function flooredDueOf(amount: bigint, pct: string, floor: string | undefined, halfUp = false): bigint {
  const d = dueOf(amount, pct, halfUp);
  if (amount < 0n) return d;
  const f = floor === undefined ? 0n : hundredths(floor);
  return d < f ? f : d;
}

/** The live due on an amount (two decimals) at a rate, at least the floor; n/a when there is no rate. */
export function due(amount: string, pct: string | undefined, floor: string | undefined): string {
  return pct === undefined ? NA : fromHundredths(flooredDueOf(hundredths(amount), pct, floor));
}

/** A rate preview: how many OPEN and PENDING claims would show a different due, and the sum of the
 *  differences (two decimals, negative when lower). */
export type RatePreviewResult = { count: number; diff: string };

/** Preview a candidate rate for a grade on every date; saves nothing. */
export function useRatePreview(sheet: string) {
  return useSubmitMutation({
    mutationFn: ({ grade, pct }: { grade: string; pct: string }) =>
      getJson<RatePreviewResult>(`${ratesPath(sheet)}/${grade}/preview?pct=${encodeURIComponent(pct)}`),
  });
}
