import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import type { Grade } from '../people/usePeople';
import type { ClaimView } from '../claims/useClaims';

/**
 * A grade's rate as the store holds it: a percent that always carries two decimals, in force from
 * its from-date (YYYY-MM-DD), or from the beginning of time when from is null.
 */
export type RateView = { grade: Grade; from: string | null; pct: string };

export const ratesKey = (sheetId: string) => ['sheet', sheetId, 'rates'] as const;

// The sheet's rates; a grade without one is not listed. Keyed under the sheet, so re-loading the
// sheet re-reads them.
export function useRates(sheetId: string) {
  return useQuery({
    queryKey: ratesKey(sheetId),
    queryFn: () => getJson<RateView[]>(`/api/sheets/${encodeURIComponent(sheetId)}/rates`),
  });
}

/**
 * The grade's rate in force on the date: the one whose from-date is the latest on or before it (a
 * rate with no from-date applies from the beginning of time); undefined when none applies.
 */
export function rateOn(rates: RateView[] | undefined, grade: Grade, date: string): string | undefined {
  let best: RateView | undefined;
  for (const r of rates ?? []) {
    if (r.grade !== grade || (r.from !== null && r.from > date)) continue;
    if (best === undefined || (best.from ?? '') < (r.from ?? '')) best = r;
  }
  return best?.pct;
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
 * An amount times a percent rate, divided by 100, rounded half to even to two decimals; 'n/a' when
 * there is no rate. Done in whole hundredths so the result is exact (amounts are never negative).
 */
export function due(amount: string, pct: string | undefined): string {
  if (pct === undefined) return 'n/a';
  // amount cents x rate hundredths-of-a-percent = due in 1/10000 of a cent.
  const exact = hundredths(amount) * hundredths(pct);
  let cents = exact / 10000n;
  const rest = exact % 10000n;
  if (rest > 5000n || (rest === 5000n && cents % 2n === 1n)) cents += 1n;
  return format(cents);
}

/** Two-decimal values added up exactly, skipping 'n/a'. */
export function sumSkippingNa(values: string[]): string {
  return format(values.filter((v) => v !== 'n/a').reduce((s, v) => s + hundredths(v), 0n));
}

/** The due raised to the floor when below it; 'n/a' stays 'n/a', and no floor (undefined) leaves it. */
export function atLeast(value: string, floor: string | undefined): string {
  if (value === 'n/a' || floor === undefined) return value;
  return hundredths(value) < hundredths(floor) ? format(hundredths(floor)) : value;
}

/**
 * A claim's due: the one fixed when it was settled, or else the figure its person's last statement
 * bound it to, or else its live due at the grade's rate on its date, but at least the sheet's floor.
 */
export function claimDue(c: ClaimView, rates: RateView[] | undefined, grade: Grade, floor: string | undefined): string {
  if (c.settledDue !== null) return c.settledDue;
  if (c.stated) return c.statedDue ?? 'n/a';
  return atLeast(due(c.amount, rateOn(rates, grade, c.date)), floor);
}
