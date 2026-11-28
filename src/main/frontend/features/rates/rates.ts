import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import type { Grade } from '../people/people';

/** A grade's rate as the store holds it: a percent with two decimals, in force from its from-date
 *  (YYYY-MM-DD; null: from the beginning of time) until the grade's next one. */
export type Rate = { grade: Grade; rate: string; from: string | null };

/** Under ['sheet', id], so loading the sheet re-reads it from the store. */
export const ratesKey = (sheet: string) => ['sheet', sheet, 'rates'] as const;

/** The sheet's rates; a grade without one has no rate. */
export function useRates(sheet: string) {
  return useQuery({
    queryKey: ratesKey(sheet),
    queryFn: () => getJson<Rate[]>(`/api/sheets/${encodeURIComponent(sheet)}/rates`),
  });
}

/** A grade's rate in force on a date (YYYY-MM-DD): the one whose from-date is the latest on or
 *  before it, a rate with no from-date applying from the beginning; undefined when none applies. */
export function rateOn(rates: Rate[] | undefined, grade: Grade, date: string | undefined): string | undefined {
  if (date === undefined) return undefined;
  let best: Rate | undefined;
  for (const r of rates ?? []) {
    if (r.grade !== grade || (r.from !== null && r.from > date)) continue;
    if (best === undefined || (best.from ?? '') < (r.from ?? '')) best = r;
  }
  return best?.rate;
}

/** A percent the form accepts: 0.00 or more, up to two decimals. */
export const PERCENT = /^\d{1,5}(\.\d{1,2})?$/;

export const NA = 'n/a';

/** A two-decimal value (e.g. "10.25") in hundredths, exactly. */
export function hundredths(value: string): bigint {
  const [whole, frac = ''] = value.trim().split('.');
  return BigInt(whole) * 100n + BigInt((frac + '00').slice(0, 2));
}

/** Hundredths shown with two decimals. */
export function format(h: bigint): string {
  const sign = h < 0n ? '-' : '';
  const abs = h < 0n ? -h : h;
  return `${sign}${abs / 100n}.${(abs % 100n).toString().padStart(2, '0')}`;
}

/**
 * The due on an amount (in hundredths) at a rate: amount times rate divided by 100, rounded half
 * to even (banker's rounding) to two decimals; in hundredths. Exact: worked in whole integers.
 */
export function dueOn(amount: bigint, rate: string): bigint {
  const product = amount * hundredths(rate); // in 1/10000 of a hundredth
  const neg = product < 0n;
  const abs = neg ? -product : product;
  let q = abs / 10000n;
  const r = abs % 10000n;
  if (r > 5000n || (r === 5000n && q % 2n === 1n)) q += 1n;
  return neg ? -q : q;
}

/** Whether a claim's figure is fixed — by settling, or bound by its person's latest statement — rather than live. */
export function fixed(claim: { settledDue: string | null; stated: boolean }): boolean {
  return claim.settledDue !== null || claim.stated;
}

/** Whether a claim keeps a fixed figure that is not n/a: settled at one, or bound to one by its person's statement. */
export function keepsFigure(claim: { settledDue: string | null; stated: boolean; statedDue: string | null }): boolean {
  return claim.settledDue !== null || (claim.stated && claim.statedDue !== null);
}

/** A claim's due figure in hundredths: the one fixed when it was settled; otherwise the one its person's latest
 *  statement bound it to; otherwise live — its amount at its grade's rate in force on the claim's date, raised to
 *  the sheet's floor (a two-decimal value) — or
 *  undefined when no rate of the grade applies then (or the bound figure was n/a). */
export function claimDue(
  claim: { amount: string; date: string; settledDue: string | null; stated: boolean; statedDue: string | null },
  grade: Grade | undefined,
  rates: Rate[] | undefined,
  floor: string,
): bigint | undefined {
  if (claim.settledDue !== null) return hundredths(claim.settledDue);
  if (claim.stated) return claim.statedDue === null ? undefined : hundredths(claim.statedDue);
  const rate = grade === undefined ? undefined : rateOn(rates, grade, claim.date);
  if (rate === undefined) return undefined;
  const due = dueOn(hundredths(claim.amount), rate);
  const least = hundredths(floor);
  return due < least ? least : due;
}
