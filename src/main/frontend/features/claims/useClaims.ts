import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** A claim; its amount comes from the server as a two-decimal string ("10.00"). */
export type Claim = { id: number; personId: number; amount: string; date: string; note: string };

export const claimsKey = (sheetId: string) => ['sheet', sheetId, 'claims'] as const;

/** Every claim on the sheet, newest first. */
export function useClaims(sheetId: string) {
  return useQuery({
    queryKey: claimsKey(sheetId),
    queryFn: () => getJson<Claim[]>(`/api/sheets/${encodeURIComponent(sheetId)}/claims`),
  });
}

/** A two-decimal amount in whole cents, so sums are exact. */
function cents(amount: string): number {
  const [whole, frac = ''] = amount.split('.');
  return Number(whole) * 100 + Number((frac + '00').slice(0, 2));
}

/** The sum of the claims' amounts, shown with two decimals. */
export function claimedTotal(claims: Claim[]): string {
  const total = claims.reduce((sum, c) => sum + cents(c.amount), 0);
  return `${Math.floor(total / 100)}.${String(total % 100).padStart(2, '0')}`;
}
