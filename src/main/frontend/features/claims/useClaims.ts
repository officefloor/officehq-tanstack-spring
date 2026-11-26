import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** A claim as the store holds it; `amount` always carries two decimals. */
export type ClaimView = { id: number; personId: number; amount: string; date: string; note: string };

export const claimsKey = (sheetId: string) => ['sheet', sheetId, 'claims'] as const;

// Every claim on the sheet, newest first. Keyed under the sheet, so re-loading the sheet re-reads them.
export function useClaims(sheetId: string) {
  return useQuery({
    queryKey: claimsKey(sheetId),
    queryFn: () => getJson<ClaimView[]>(`/api/sheets/${encodeURIComponent(sheetId)}/claims`),
  });
}

/** Amounts are added in whole cents, so the sum is exact. */
function cents(amount: string): number {
  const [whole, frac = ''] = amount.split('.');
  return Number(whole) * 100 + Number((frac + '00').slice(0, 2));
}

/** The sum of these claims' amounts, with two decimals. */
export function claimed(claims: ClaimView[]): string {
  const total = claims.reduce((sum, c) => sum + cents(c.amount), 0);
  return `${Math.floor(total / 100)}.${String(total % 100).padStart(2, '0')}`;
}
