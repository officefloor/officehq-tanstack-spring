import { useQuery } from '@tanstack/react-query';
import { asUser, getJson, postJson, putJson } from '../../api/http';
import { useCurrentUser } from '../session/session';
import { sheetKey } from '../sheet/sheet';

/** A sheet's rate for a grade, as the store holds it: a percent with two decimals ("12.50"), in force
 *  from its from-date (YYYY-MM-DD; null: from the beginning of time) until the grade's next one, and
 *  no later than its to-date (inclusive; null: no end). */
export type Rate = { grade: string; from: string | null; to: string | null; pct: string;
  /** How many levels up the sheet chain the rate comes from: 0 (or missing) for the sheet's own,
   *  1 for its parent's, and so on. */
  level?: number;
  /** The rate's version count: setting it again for its grade and from-date keeps the value it
   *  replaces as an older version; the one shown (and in force) is always the newest. */
  version?: number;
  /** Set on a forward-only rate (saved with a from-date on or after the sheet's today): the highest
   *  claim id there was when it was saved; it applies only to claims added with a higher one.
   *  null (or missing): it applies to every claim. */
  forwardAfter?: number | null;
  /** On a forward-only rate, its older versions, newest first: a claim it does not apply to takes
   *  the newest of them that does (none: the rate does not apply to that claim). */
  earlier?: Rate[] };

/** The version of a rate that applies to a claim added with {@code addedSeq} (undefined: no
 *  particular claim, the rate in force regardless of when claims were added); undefined when none. */
function versionFor(r: Rate, addedSeq: number | undefined): Rate | undefined {
  const applies = (v: Rate) => v.forwardAfter == null || addedSeq === undefined || addedSeq > v.forwardAfter;
  if (applies(r)) return r;
  return (r.earlier ?? []).find(applies);
}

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

/** A steward withdraws the grade's newest rate version for the from-date (null: the one with none):
 *  the version before it applies again, or with none the rate is gone. */
export function withdrawRate(sheetId: string, grade: string, from: string | null, user: string): Promise<void> {
  return postJson<void>(`${base(sheetId)}/${encodeURIComponent(grade)}/withdraw`, { from }, asUser(user));
}

/** Sets a rate per line of grade,rate,from,to (from and to may be absent or blank), in order, or
 *  none when any line is refused; answers how many were set. */
export function importRates(sheetId: string, text: string, user: string): Promise<{ set: number }> {
  return postJson<{ set: number }>(`${base(sheetId)}/import`, { text }, asUser(user));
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

/** A grade's rate in force on a date (YYYY-MM-DD) — for a claim added with {@code addedSeq} when
 *  given, a forward-only rate saved after it was added not counting (see versionFor): the one with the latest from-date on or before
 *  it, a rate with no from-date applying from the beginning of time; when that is none, or that
 *  rate's to-date is before the date, the one in force at the nearest level up the sheet chain;
 *  undefined (n/a) when no level has one. */
export function rateOn(rates: Rate[] | undefined, grade: string, date: string, addedSeq?: number): string | undefined {
  const levels = Math.max(0, ...(rates ?? []).map((r) => r.level ?? 0));
  for (let level = 0; level <= levels; level++) {
    const pct = rateOnLevel(rates, level, grade, date, addedSeq);
    if (pct !== undefined) return pct;
  }
  return undefined;
}

function rateOnLevel(rates: Rate[] | undefined, level: number, grade: string, date: string,
  addedSeq: number | undefined): string | undefined {
  let best: Rate | undefined;
  for (const stored of rates ?? []) {
    const r = versionFor(stored, addedSeq);
    if (r === undefined || (stored.level ?? 0) !== level || r.grade !== grade || (r.from !== null && r.from > date)) continue;
    if (best === undefined || (best.from ?? '') < (r.from ?? '')) best = r;
  }
  if (best?.to != null && best.to < date) return undefined;
  return best?.pct;
}

/** The sheet's own rates (not those it takes from its parents). */
export function ownRates(rates: Rate[] | undefined): Rate[] {
  return (rates ?? []).filter((r) => (r.level ?? 0) === 0);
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
