import { useQuery } from '@tanstack/react-query';
import { asUser, getJson, putJson } from '../../api/http';
import { useCurrentUser } from '../session/session';
import { sheetKey } from '../sheet/sheet';

/** A sheet's rate for a grade, as the store holds it: a percent with two decimals ("12.50"), in force
 *  from its from-date (YYYY-MM-DD; null: from the beginning of time) until the grade's next one, and
 *  no later than its to-date (inclusive; null: no end). */
export type Rate = { grade: string; from: string | null; to: string | null; pct: string };

/** Under the sheet's key, so loading the sheet re-reads its rates. */
export const ratesKey = (sheetId: string) => [...sheetKey(sheetId), 'rates'] as const;

const base = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}/rates`;

export function setRate(sheetId: string, grade: string, pct: string, from: string, to: string, user: string): Promise<Rate> {
  return putJson<Rate>(
    `${base(sheetId)}/${encodeURIComponent(grade)}`,
    {
      pct: pct.trim() === '' ? null : pct.trim(),
      from: from.trim() === '' ? null : from.trim(),
      to: to.trim() === '' ? null : to.trim(),
    },
    asUser(user),
  );
}

/** A rate preview: how many OPEN and PENDING claims of people on the grade would show a different
 *  due at the candidate percent on every date, and the sum of the differences (two decimals). */
export type RatePreview = { count: number; diff: string };

/** Previews a candidate percent for a grade; the server saves and audits nothing. */
export function previewRate(sheetId: string, grade: string, pct: string, user: string): Promise<RatePreview> {
  return getJson<RatePreview>(
    `${base(sheetId)}/${encodeURIComponent(grade)}/preview?pct=${encodeURIComponent(pct.trim())}`,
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
 *  it, a rate with no from-date applying from the beginning of time; undefined (n/a) when none, or
 *  when that rate's to-date is before the date. */
export function rateOn(rates: Rate[] | undefined, grade: string, date: string): string | undefined {
  let best: Rate | undefined;
  for (const r of rates ?? []) {
    if (r.grade !== grade || (r.from !== null && r.from > date)) continue;
    if (best === undefined || (best.from ?? '') < (r.from ?? '')) best = r;
  }
  if (best?.to != null && best.to < date) return undefined;
  return best?.pct;
}

/** A two-decimal value ("12.34") as a whole number of hundredths, exactly. */
export function hundredths(value: string): bigint {
  const trimmed = value.trim();
  const negative = trimmed.startsWith('-');
  const [whole, frac = ''] = trimmed.replace(/^[-+]/, '').split('.');
  const abs = BigInt(whole || '0') * 100n + BigInt((frac + '00').slice(0, 2));
  return negative ? -abs : abs;
}

/** Hundredths as a two-decimal string. */
export function fromCents(cents: bigint): string {
  const sign = cents < 0n ? '-' : '';
  const abs = cents < 0n ? -cents : cents;
  return `${sign}${abs / 100n}.${(abs % 100n).toString().padStart(2, '0')}`;
}

/** A product of two hundredths values (in 1/10000 of a cent) rounded to whole cents: half up
 *  (away from zero) when `halfUp`, else half to even (banker's rounding). */
export function roundCents(product: bigint, halfUp: boolean): bigint {
  const abs = product < 0n ? -product : product;
  let rounded = abs / 10000n;
  const rest = abs % 10000n;
  if (rest > 5000n || (rest === 5000n && (halfUp || rounded % 2n === 1n))) rounded += 1n;
  return product < 0n ? -rounded : rounded;
}

/**
 * The due on an amount at a rate: amount × rate ÷ 100, rounded to two decimals (half up when
 * `halfUp`, else half to even), in cents; undefined (n/a) when there is no rate. Exact: amount and
 * rate are both in hundredths, so the product is in 1/10000 of a cent-percent and divides by 10000.
 */
export function dueCents(amount: string, rate: string | undefined, halfUp = false): bigint | undefined {
  if (rate === undefined) return undefined;
  return roundCents(hundredths(amount) * hundredths(rate), halfUp);
}

/** A due as the screen shows it: two decimals, or n/a. */
export function showDue(cents: bigint | undefined): string {
  return cents === undefined ? 'n/a' : fromCents(cents);
}
