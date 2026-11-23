import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** A sheet's rate for one grade; `rate` is a percent string with exactly two decimals, in force from
 *  `from` (yyyy-mm-dd), or from the beginning of time when `from` is null. */
export type Rate = { grade: string; from: string | null; rate: string };

/** The query key for the sheet's rates; loading the sheet resets everything under ['sheet', id]. */
export const ratesKey = (sheetId: string) => ['sheet', sheetId, 'rates'] as const;

/** The sheet's rates, by grade then from-date (from the start first). */
export function useRates(sheetId: string) {
  return useQuery({
    queryKey: ratesKey(sheetId),
    queryFn: () => getJson<Rate[]>(`/api/sheets/${encodeURIComponent(sheetId)}/rates`),
  });
}

/** Looks up a grade's rate in force on a day (yyyy-mm-dd); undefined when none applies. */
export type RateOn = (grade: string, day: string) => string | undefined;

/** The grade's rate in force on a day: the one with the latest from-date on or before it, a rate
 *  with no from-date applying from the beginning of time. */
export function rateOn(rates: Rate[], grade: string, day: string): string | undefined {
  // yyyy-mm-dd compares as text; no from-date ('') sorts before every date.
  let best: Rate | undefined;
  for (const r of rates) {
    if (r.grade !== grade || (r.from ?? '') > day) continue;
    if (best === undefined || (r.from ?? '') > (best.from ?? '')) best = r;
  }
  return best?.rate;
}

/** The sheet's rates as a lookup of each grade's rate in force on a day. */
export function useRateOn(sheetId: string): RateOn {
  const rates = useRates(sheetId).data ?? [];
  return (grade, day) => rateOn(rates, grade, day);
}

/** A percent as entered: 0 or more, with up to two decimals. */
export const PCT = /^\d+(\.\d{1,2})?$/;

export const NA = 'n/a';

/** A two-decimal string as a whole number of hundredths. */
export function hundredths(v: string): bigint {
  const [whole, frac = ''] = v.split('.');
  return BigInt(whole) * 100n + BigInt((frac + '00').slice(0, 2));
}

/** A whole number of hundredths shown with two decimals. */
export function showHundredths(n: bigint): string {
  return `${n / 100n}.${(n % 100n).toString().padStart(2, '0')}`;
}

/**
 * An amount times a percent, divided by 100, in hundredths, rounded half to even (an exact half
 * rounds to the even hundredth: 1.025 → 1.02, 1.035 → 1.04; both are 0 or more). Null when there
 * is no rate.
 */
export function due(amount: string, rate: string | undefined): bigint | null {
  if (rate === undefined) return null;
  // hundredths × hundredths = 1/10000 units; /100 for the percent; back to hundredths: /10000 more
  const product = hundredths(amount) * hundredths(rate);
  const q = product / 10000n;
  const r = product % 10000n;
  return r > 5000n || (r === 5000n && q % 2n === 1n) ? q + 1n : q;
}


/** A due shown on screen: two decimals, or n/a when there is no rate. */
export const showDue = (d: bigint | null): string => (d === null ? NA : showHundredths(d));
