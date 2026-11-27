import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { useCurrentSheet } from '../session/session';
import { useSheetToday } from '../sheet/sheet';

/** A grade's rate, applying from its from-date (null: from the beginning of time). */
export type Rate = { grade: string; pct: string; from: string | null };

export const ratesKey = (sheet: string) => ['sheet', sheet, 'rates'] as const;

/** The rates set on the active sheet, by grade. Kept under ['sheet', id]. */
export function useRates() {
  const [sheet] = useCurrentSheet();
  return useQuery({
    queryKey: ratesKey(sheet),
    queryFn: () => getJson<Rate[]>(`/api/sheets/${encodeURIComponent(sheet)}/rates`),
    enabled: sheet !== '',
  });
}

export const NA = 'n/a';

/** A two-decimal amount ("12.34") as exact hundredths. */
function hundredths(v: string): bigint {
  const [whole, frac = ''] = v.trim().split('.');
  return BigInt(whole || '0') * 100n + BigInt((frac + '00').slice(0, 2));
}

function show(h: bigint): string {
  const s = h.toString().padStart(3, '0');
  return `${s.slice(0, -2)}.${s.slice(-2)}`;
}

/**
 * An amount times a percent, divided by 100, rounded half to even (banker's rounding) to two
 * decimals — computed exactly. Both are two-decimal strings; amounts and rates are never negative.
 */
export function applyRate(amount: string, pct: string): string {
  const product = hundredths(amount) * hundredths(pct); // in 1/10000 of a cent
  let cents = product / 10000n;
  const rest = product % 10000n;
  if (rest > 5000n || (rest === 5000n && cents % 2n === 1n)) cents += 1n;
  return show(cents);
}

/** Two-decimal values added up exactly, skipping n/a. */
export function sumKnown(values: string[]): string {
  return show(values.filter((v) => v !== NA).reduce((t, v) => t + hundredths(v), 0n));
}

/**
 * A grade's rate (two-decimal percent) in force on a date (yyyy-mm-dd): the one whose from-date is
 * the latest on or before it, a rate with no from-date applying from the beginning of time.
 * Undefined when no rate applies on that date.
 */
export function rateOn(rates: Rate[], grade: string | undefined, date: string): string | undefined {
  let best: Rate | undefined;
  for (const r of rates) {
    if (r.grade !== grade || (r.from !== null && r.from > date)) continue;
    if (best === undefined || (best.from ?? '') < (r.from ?? '')) best = r;
  }
  return best?.pct;
}

/** Each grade's rate (two-decimal percent) in force on a date, for grades that have one then. */
export function ratesOn(rates: Rate[], date: string): Map<string, string> {
  const byGrade = new Map<string, string>();
  for (const g of new Set(rates.map((r) => r.grade))) {
    const pct = rateOn(rates, g, date);
    if (pct !== undefined) byGrade.set(g, pct);
  }
  return byGrade;
}

/** Each grade's rate in force on the sheet's today, for grades that have one then. */
export function useRateByGrade(): Map<string, string> {
  const rates = useRates();
  const today = useSheetToday();
  return ratesOn(rates.data ?? [], today);
}

/**
 * An amount's due for a grade on a date, raised to the floor (two decimals) when below it: n/a when
 * no rate of the grade applies on that date.
 */
export function dueOn(amount: string, grade: string | undefined, rates: Rate[], date: string, floor: string): string {
  const pct = rateOn(rates, grade, date);
  if (pct === undefined) return NA;
  const due = applyRate(amount, pct);
  return hundredths(due) < hundredths(floor) ? show(hundredths(floor)) : due;
}

type DueClaim = { amount: string; date: string; settledDue: string | null; stated?: boolean; statedDue?: string | null };

/** The figure a claim keeps whatever rates or grades do: settled, else bound by its statement; null when live. */
export function fixedDue(claim: DueClaim): string | null {
  return claim.settledDue ?? (claim.stated ? (claim.statedDue ?? null) : null);
}

/**
 * A claim's due figure: the one fixed when it was settled, else the one its person's last statement
 * bound (n/a when it was), else live at the rate on its date, at least the sheet's floor (n/a when
 * no rate).
 */
export function claimDue(claim: DueClaim, grade: string | undefined, rates: Rate[], floor: string): string {
  if (claim.settledDue !== null) return claim.settledDue;
  if (claim.stated) return claim.statedDue ?? NA;
  return dueOn(claim.amount, grade, rates, claim.date, floor);
}
