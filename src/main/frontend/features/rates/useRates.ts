import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import type { Grade } from '../people/usePeople';
import type { ClaimView } from '../claims/useClaims';

/** A grade's rate as the store holds it: a percent that always carries two decimals. */
export type RateView = { grade: Grade; pct: string };

export const ratesKey = (sheetId: string) => ['sheet', sheetId, 'rates'] as const;

// The sheet's rates; a grade without one is not listed. Keyed under the sheet, so re-loading the
// sheet re-reads them.
export function useRates(sheetId: string) {
  return useQuery({
    queryKey: ratesKey(sheetId),
    queryFn: () => getJson<RateView[]>(`/api/sheets/${encodeURIComponent(sheetId)}/rates`),
  });
}

/** The rate for the grade, or undefined when it has none. */
export function rateFor(rates: RateView[] | undefined, grade: Grade): string | undefined {
  return rates?.find((r) => r.grade === grade)?.pct;
}

/** A two-decimal string as a whole number of hundredths, exactly. */
function hundredths(value: string): bigint {
  const [whole, frac = ''] = value.split('.');
  return BigInt(whole) * 100n + BigInt((frac + '00').slice(0, 2));
}

function format(cents: bigint): string {
  return `${cents / 100n}.${String(cents % 100n).padStart(2, '0')}`;
}

/**
 * An amount times a percent rate, divided by 100, rounded half up to two decimals; 'n/a' when
 * there is no rate. Done in whole hundredths so the result is exact (amounts are never negative).
 */
export function due(amount: string, pct: string | undefined): string {
  if (pct === undefined) return 'n/a';
  // amount cents x rate hundredths-of-a-percent = due in 1/10000 of a cent.
  return format((hundredths(amount) * hundredths(pct) + 5000n) / 10000n);
}

/** Two-decimal values added up exactly, skipping 'n/a'. */
export function sumSkippingNa(values: string[]): string {
  return format(values.filter((v) => v !== 'n/a').reduce((s, v) => s + hundredths(v), 0n));
}

/** A claim's due: the one fixed when it was settled, or else its live due at the rate. */
export function claimDue(c: ClaimView, pct: string | undefined): string {
  return c.settledDue ?? due(c.amount, pct);
}
