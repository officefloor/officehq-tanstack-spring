import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useSubmitMutation } from '../../api/useSubmitMutation';
import { getJson, putJson } from '../../api/http';
import { useCurrentUser } from '../session/session';

/** A grade's rate: a percent with two decimals ("12.50"), from a date (YYYY-MM-DD; null when it
 *  applies from the beginning of time). */
export type Rate = { grade: string; pct: string; from: string | null };
/** A rate as entered: the from-date blank for one from the beginning of time. */
export type RateFields = { grade: string; pct: string; from: string };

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
    mutationFn: ({ grade, pct, from }: RateFields) =>
      putJson<Rate>(`${ratesPath(sheet)}/${grade}`, { user, pct, from }),
    onSuccess: () => client.invalidateQueries({ queryKey: ['rates', sheet] }),
  });
}

/** The rate (percent, two decimals) for a grade in force on a date (YYYY-MM-DD): the one with the
 *  latest from-date on or before it (a rate with no from-date applies from the beginning of time).
 *  Undefined when the grade has none that applies by then. */
export function rateOf(rates: Rate[] | undefined, grade: string | undefined, date: string): string | undefined {
  let best: Rate | undefined;
  for (const r of rates ?? []) {
    if (r.grade !== grade || (r.from !== null && r.from > date)) continue;
    if (best === undefined || (best.from ?? '') < (r.from ?? '')) best = r;
  }
  return best?.pct;
}

/** A decimal of two places ("13.50") as an exact whole number of hundredths. */
export function hundredths(value: string): bigint {
  const [whole, frac = ''] = value.split('.');
  return BigInt(whole) * 100n + BigInt((frac + '00').slice(0, 2));
}

/** Hundredths as a decimal of two places. */
export function fromHundredths(n: bigint): string {
  return `${n / 100n}.${String(n % 100n).padStart(2, '0')}`;
}

/** An amount (in hundredths) times a percent rate, divided by 100, rounded half to even to two
 *  decimals; in hundredths. Both are 0 or more. */
export function dueOf(amount: bigint, pct: string): bigint {
  const exact = amount * hundredths(pct);
  const q = exact / 10000n;
  const r = exact % 10000n;
  return r > 5000n || (r === 5000n && q % 2n === 1n) ? q + 1n : q;
}

/** The live due on an amount (in hundredths) at a rate, but at least the sheet's floor (two
 *  decimals; none while not known); in hundredths. */
export function flooredDueOf(amount: bigint, pct: string, floor: string | undefined): bigint {
  const d = dueOf(amount, pct);
  const f = floor === undefined ? 0n : hundredths(floor);
  return d < f ? f : d;
}

/** The live due on an amount (two decimals) at a rate, at least the floor; n/a when there is no rate. */
export function due(amount: string, pct: string | undefined, floor: string | undefined): string {
  return pct === undefined ? NA : fromHundredths(flooredDueOf(hundredths(amount), pct, floor));
}
