import { useQuery } from '@tanstack/react-query';
import { asUser, getJson, putJson } from '../../api/http';
import { useCurrentUser } from '../session/session';
import { sheetKey } from '../sheet/sheet';

/** A sheet's rate for a grade, as the store holds it: a percent with two decimals ("12.50"), in force
 *  from its from-date (YYYY-MM-DD; null: from the beginning of time) until the grade's next one. */
export type Rate = { grade: string; from: string | null; pct: string };

/** Under the sheet's key, so loading the sheet re-reads its rates. */
export const ratesKey = (sheetId: string) => [...sheetKey(sheetId), 'rates'] as const;

const base = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}/rates`;

export function setRate(sheetId: string, grade: string, pct: string, from: string, user: string): Promise<Rate> {
  return putJson<Rate>(
    `${base(sheetId)}/${encodeURIComponent(grade)}`,
    { pct: pct.trim() === '' ? null : pct.trim(), from: from.trim() === '' ? null : from.trim() },
    asUser(user),
  );
}

/** The sheet's rates: by grade, the one with no from-date first, then by from-date. */
export function useRates(sheetId: string) {
  const [user] = useCurrentUser();
  return useQuery({
    queryKey: ratesKey(sheetId),
    queryFn: () => getJson<Rate[]>(base(sheetId), asUser(user)),
    enabled: sheetId !== '' && user !== '',
  });
}

/** A grade's rate in force on a date (YYYY-MM-DD): the one with the latest from-date on or before
 *  it, a rate with no from-date applying from the beginning of time; undefined (n/a) when none. */
export function rateOn(rates: Rate[] | undefined, grade: string, date: string): string | undefined {
  let best: Rate | undefined;
  for (const r of rates ?? []) {
    if (r.grade !== grade || (r.from !== null && r.from > date)) continue;
    if (best === undefined || (best.from ?? '') < (r.from ?? '')) best = r;
  }
  return best?.pct;
}

/** A two-decimal value ("12.34") as a whole number of hundredths, exactly. */
export function hundredths(value: string): bigint {
  const [whole, frac = ''] = value.trim().split('.');
  return BigInt(whole || '0') * 100n + BigInt((frac + '00').slice(0, 2));
}

/** Hundredths as a two-decimal string. */
export function fromCents(cents: bigint): string {
  const sign = cents < 0n ? '-' : '';
  const abs = cents < 0n ? -cents : cents;
  return `${sign}${abs / 100n}.${(abs % 100n).toString().padStart(2, '0')}`;
}

/**
 * The due on an amount at a rate: amount × rate ÷ 100, rounded half to even (banker's rounding) to
 * two decimals, in cents; undefined (n/a) when there is no rate. Exact: amount and rate are both
 * in hundredths, so the product is in 1/10000 of a cent-percent and divides by 10000.
 */
export function dueCents(amount: string, rate: string | undefined): bigint | undefined {
  if (rate === undefined) return undefined;
  const product = hundredths(amount) * hundredths(rate);
  const abs = product < 0n ? -product : product;
  let rounded = abs / 10000n;
  const rest = abs % 10000n;
  if (rest > 5000n || (rest === 5000n && rounded % 2n === 1n)) rounded += 1n;
  return product < 0n ? -rounded : rounded;
}

/** A due as the screen shows it: two decimals, or n/a. */
export function showDue(cents: bigint | undefined): string {
  return cents === undefined ? 'n/a' : fromCents(cents);
}
