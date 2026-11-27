import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { useCurrentSheet } from '../session/session';

export type Rate = { grade: string; pct: string };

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
 * An amount times a percent, divided by 100, rounded half up (away from zero) to two decimals —
 * computed exactly. Both are two-decimal strings; amounts and rates are never negative.
 */
export function applyRate(amount: string, pct: string): string {
  const product = hundredths(amount) * hundredths(pct); // in 1/10000 of a cent-percent
  return show((product + 5000n) / 10000n);
}

/** Two-decimal values added up exactly, skipping n/a. */
export function sumKnown(values: string[]): string {
  return show(values.filter((v) => v !== NA).reduce((t, v) => t + hundredths(v), 0n));
}

/** Each grade's rate (two-decimal percent), for grades that have one. */
export function useRateByGrade(): Map<string, string> {
  const rates = useRates();
  return new Map((rates.data ?? []).map((r) => [r.grade, r.pct]));
}

/** An amount's due for a grade: n/a when the grade has no rate. */
export function dueFor(amount: string, grade: string | undefined, rates: Map<string, string>): string {
  const pct = grade === undefined ? undefined : rates.get(grade);
  return pct === undefined ? NA : applyRate(amount, pct);
}
