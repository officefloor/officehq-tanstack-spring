import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** A claim as the store holds it: the amount with two decimals, the date as YYYY-MM-DD. */
export type Claim = { id: number; personId: number; amount: string; date: string; note: string };

/** Under ['sheet', id], so loading the sheet re-reads it from the store. */
export const claimsKey = (sheet: string) => ['sheet', sheet, 'claims'] as const;

/** Every claim on the sheet, newest first. */
export function useClaims(sheet: string) {
  return useQuery({
    queryKey: claimsKey(sheet),
    queryFn: () => getJson<Claim[]>(`/api/sheets/${encodeURIComponent(sheet)}/claims`),
  });
}

/** An amount the form accepts: 0.00 or more, up to two decimals. */
export const AMOUNT = /^\d{1,10}(\.\d{1,2})?$/;

/** The sum of amounts, with two decimals; added in whole cents so no rounding creeps in. */
export function total(claims: Claim[]): string {
  const cents = claims.reduce((sum, c) => sum + Math.round(Number(c.amount) * 100), 0);
  return (cents / 100).toFixed(2);
}
