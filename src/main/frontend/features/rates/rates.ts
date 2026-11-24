import { useQuery } from '@tanstack/react-query';
import { asUser, getJson, putJson } from '../../api/http';
import { useCurrentUser } from '../session/session';
import { sheetKey } from '../sheet/sheet';

/** A sheet's rate for a grade, as the store holds it: a percent with two decimals ("12.50"). */
export type Rate = { grade: string; pct: string };

/** Under the sheet's key, so loading the sheet re-reads its rates. */
export const ratesKey = (sheetId: string) => [...sheetKey(sheetId), 'rates'] as const;

const base = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}/rates`;

export function setRate(sheetId: string, grade: string, pct: string, user: string): Promise<Rate> {
  return putJson<Rate>(`${base(sheetId)}/${encodeURIComponent(grade)}`, { pct: pct.trim() === '' ? null : pct.trim() }, asUser(user));
}

/** The sheet's rates, one per grade that has one. */
export function useRates(sheetId: string) {
  const [user] = useCurrentUser();
  return useQuery({
    queryKey: ratesKey(sheetId),
    queryFn: () => getJson<Rate[]>(base(sheetId), asUser(user)),
    enabled: sheetId !== '' && user !== '',
  });
}

/** The rate for each grade that has one. */
export function rateByGrade(rates: Rate[] | undefined): Map<string, string> {
  return new Map((rates ?? []).map((r) => [r.grade, r.pct]));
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
 * The due on an amount at a rate: amount × rate ÷ 100, rounded half up (a half away from zero) to
 * two decimals, in cents; undefined (n/a) when there is no rate. Exact: amount and rate are both
 * in hundredths, so the product is in 1/10000 of a cent-percent and divides by 10000.
 */
export function dueCents(amount: string, rate: string | undefined): bigint | undefined {
  if (rate === undefined) return undefined;
  const product = hundredths(amount) * hundredths(rate);
  const abs = product < 0n ? -product : product;
  const rounded = (abs + 5000n) / 10000n;
  return product < 0n ? -rounded : rounded;
}

/** A due as the screen shows it: two decimals, or n/a. */
export function showDue(cents: bigint | undefined): string {
  return cents === undefined ? 'n/a' : fromCents(cents);
}
