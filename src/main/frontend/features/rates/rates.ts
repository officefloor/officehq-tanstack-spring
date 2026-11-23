import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import type { Claim } from '../claims/claims';
import { gradeOn } from '../people/people';
import type { Person } from '../people/people';
import { useSettings } from '../roles/roles';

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
  const negative = v.trim().startsWith('-');
  const [whole, frac = ''] = v.trim().replace(/^[-+]/, '').split('.');
  const n = BigInt(whole || '0') * 100n + BigInt((frac + '00').slice(0, 2));
  return negative ? -n : n;
}

/** A whole number of hundredths shown with two decimals. */
export function showHundredths(n: bigint): string {
  const a = n < 0n ? -n : n;
  return `${n < 0n ? '-' : ''}${a / 100n}.${(a % 100n).toString().padStart(2, '0')}`;
}

/** A product in 1/10000 units back to hundredths, rounded half to even (symmetric about zero). */
export function roundHalfEven(product: bigint): bigint {
  const a = product < 0n ? -product : product;
  const q = a / 10000n;
  const r = a % 10000n;
  const rounded = r > 5000n || (r === 5000n && q % 2n === 1n) ? q + 1n : q;
  return product < 0n ? -rounded : rounded;
}

/**
 * An amount times a percent, divided by 100, in hundredths, rounded half to even (an exact half
 * rounds to the even hundredth: 1.025 → 1.02, 1.035 → 1.04; a negative amount rounds the same way
 * about zero). Null when there is no rate.
 */
export function due(amount: string, rate: string | undefined): bigint | null {
  if (rate === undefined) return null;
  // hundredths × hundredths = 1/10000 units; /100 for the percent; back to hundredths: /10000 more
  return roundHalfEven(hundredths(amount) * hundredths(rate));
}


/** The floor every live due starts at on a new sheet: 1.00, in hundredths. */
export const DEFAULT_FLOOR = 100n;

/** The sheet's floor in hundredths: a claim's live due is at least it. */
export function useFloor(sheetId: string): bigint {
  const floor = useSettings(sheetId).data?.floor;
  return floor === undefined ? DEFAULT_FLOOR : hundredths(floor);
}

/** A live due raised to the floor; null (no rate) stays null. A correction (a negative amount) has
 *  no floor. */
export function liveDue(amount: string, rate: string | undefined, floor: bigint): bigint | null {
  const d = due(amount, rate);
  return d === null || d >= floor || hundredths(amount) < 0n ? d : floor;
}

/** A due shown on screen: two decimals, or n/a when there is no rate. */
export const showDue = (d: bigint | null): string => (d === null ? NA : showHundredths(d));

/** A due figure as a whole number of hundredths, or null for none. */
export const figureOf = (v: string | null): bigint | null => (v === null ? null : hundredths(v));

/** A claim's due: the figure fixed when it was settled, else the figure its person's last statement
 *  bound it to, else its amount times its person's grade rate in force on the claim's date, raised
 *  to the sheet's floor (n/a when no rate applies). */
export function claimDue(claim: Claim, person: Person, rate: RateOn, floor: bigint): bigint | null {
  if (claim.settledDue !== null) return hundredths(claim.settledDue);
  if (claim.stated) return figureOf(claim.statedDue);
  return liveDue(claim.amount, rate(gradeOn(person, claim.date), claim.date), floor);
}


/** A counting claim's figure in a total: a settled claim's frozen figure, else the figure its
 *  person's last statement bound it to, else (unless settled with no frozen figure) its live due
 *  raised to the floor;
 *  null when it has none. */
export function countingFigure(claim: Claim, person: Person, rate: RateOn, floor: bigint): bigint | null {
  if (claim.settledDue !== null) return hundredths(claim.settledDue);
  if (claim.stated) return figureOf(claim.statedDue);
  if (claim.status === 'SETTLED') return null;
  return liveDue(claim.amount, rate(gradeOn(person, claim.date), claim.date), floor);
}
