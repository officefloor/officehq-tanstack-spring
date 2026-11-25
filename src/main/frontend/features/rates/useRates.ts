import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import type { Grade } from '../people/usePeople';

/** A grade's rate on the sheet: a percent as a two-decimal string ("12.50"). */
export type Rate = { grade: Grade; pct: string };

export const ratesKey = (sheetId: string) => ['sheet', sheetId, 'rates'] as const;

/** The sheet's rates, one per grade that has one. */
export function useRates(sheetId: string) {
  return useQuery({
    queryKey: ratesKey(sheetId),
    queryFn: () => getJson<Rate[]>(`/api/sheets/${encodeURIComponent(sheetId)}/rates`),
  });
}

/** The rate for a grade, or undefined when the grade has none. */
export function rateFor(rates: Rate[] | undefined, grade: Grade): string | undefined {
  return rates?.find((r) => r.grade === grade)?.pct;
}

/** A two-decimal string in whole hundredths, exact. */
export function hundredths(value: string): bigint {
  const [whole, frac = ''] = value.trim().split('.');
  return BigInt(whole || '0') * 100n + BigInt((frac + '00').slice(0, 2));
}

/** Whole hundredths shown with two decimals. */
export function showHundredths(n: bigint): string {
  const sign = n < 0n ? '-' : '';
  const abs = n < 0n ? -n : n;
  return `${sign}${abs / 100n}.${String(abs % 100n).padStart(2, '0')}`;
}

/**
 * An amount (in hundredths) times a rate (percent, in hundredths), divided by 100, rounded half up
 * (a half rounds away from zero) to hundredths.
 */
export function dueOf(amount: bigint, pct: bigint): bigint {
  const exact = amount * pct;              // in units of 1/10000 of a hundredth
  const neg = exact < 0n;
  const abs = neg ? -exact : exact;
  const rounded = (abs + 5000n) / 10000n;
  return neg ? -rounded : rounded;
}

/** The due on an amount at a grade's rate, shown with two decimals, or "n/a" with no rate. */
export function due(amount: string, pct: string | undefined): string {
  return pct === undefined ? 'n/a' : showHundredths(dueOf(hundredths(amount), hundredths(pct)));
}

