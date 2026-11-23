import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** The sheet's rate for one grade; `rate` is a percent string with exactly two decimals. */
export type Rate = { grade: string; rate: string };

/** The query key for the sheet's rates; loading the sheet resets everything under ['sheet', id]. */
export const ratesKey = (sheetId: string) => ['sheet', sheetId, 'rates'] as const;

/** The sheet's rates, one per grade that has one. */
export function useRates(sheetId: string) {
  return useQuery({
    queryKey: ratesKey(sheetId),
    queryFn: () => getJson<Rate[]>(`/api/sheets/${encodeURIComponent(sheetId)}/rates`),
  });
}

/** The rate for each grade that has one, by grade. */
export function useRateByGrade(sheetId: string): Map<string, string> {
  const rates = useRates(sheetId);
  return new Map((rates.data ?? []).map((r) => [r.grade, r.rate]));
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
 * An amount times a percent, divided by 100, in hundredths, rounded half up (a half rounds away
 * from zero; both are 0 or more). Null when there is no rate.
 */
export function due(amount: string, rate: string | undefined): bigint | null {
  if (rate === undefined) return null;
  // hundredths × hundredths = 1/10000 units; /100 for the percent; back to hundredths: /10000 more
  const product = hundredths(amount) * hundredths(rate);
  return (product + 5000n) / 10000n;
}


/** A due shown on screen: two decimals, or n/a when there is no rate. */
export const showDue = (d: bigint | null): string => (d === null ? NA : showHundredths(d));
