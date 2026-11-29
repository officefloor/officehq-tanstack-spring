import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { getJson, putJson } from '../../api/http';
import { useCurrentUser } from '../session/session';

/** A grade's rate: a percent with two decimals ("12.50"). */
export type Rate = { grade: string; pct: string };

/** A rate as entered: a percent 0.00 or more, with up to two decimals. */
export const PCT = /^\d{1,5}(\.\d{1,2})?$/;

/** What a due shows when its grade has no rate. */
export const NA = 'n/a';

const ratesPath = (sheet: string) => `/api/sheets/${encodeURIComponent(sheet)}/rates`;

/** The sheet's rates, by grade. */
export function useRates(sheet: string) {
  return useQuery({
    queryKey: ['rates', sheet],
    queryFn: () => getJson<Rate[]>(ratesPath(sheet)),
  });
}

/** Set a grade's rate. */
export function useSetRate(sheet: string) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useMutation({
    mutationFn: ({ grade, pct }: Rate) => putJson<Rate>(`${ratesPath(sheet)}/${grade}`, { user, pct }),
    onSuccess: () => client.invalidateQueries({ queryKey: ['rates', sheet] }),
  });
}

/** The rate (percent, two decimals) for a grade, or undefined when it has none. */
export function rateOf(rates: Rate[] | undefined, grade: string | undefined): string | undefined {
  return rates?.find((r) => r.grade === grade)?.pct;
}

/** A decimal of two places ("13.50") as an exact whole number of hundredths. */
export function hundredths(value: string): bigint {
  const [whole, frac = ''] = value.split('.');
  return BigInt(whole) * 100n + BigInt((frac + '00').slice(0, 2));
}

/** Hundredths as a decimal of two places. */
export function fromHundredths(n: bigint): string {
  return `${n / 100n}.${String(n % 100n).padStart(2, '0')}`;
}

/** An amount (in hundredths) times a percent rate, divided by 100, rounded half up to two
 *  decimals; in hundredths. Both are 0 or more, so half up is half away from zero. */
export function dueOf(amount: bigint, pct: string): bigint {
  return (amount * hundredths(pct) + 5000n) / 10000n;
}

/** The due on an amount (two decimals) at a rate, or n/a when there is no rate. */
export function due(amount: string, pct: string | undefined): string {
  return pct === undefined ? NA : fromHundredths(dueOf(hundredths(amount), pct));
}
