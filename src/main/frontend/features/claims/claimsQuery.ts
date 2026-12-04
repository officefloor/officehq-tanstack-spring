import { useQuery } from '@tanstack/react-query';
import { getJson, postJson, putJson } from '../../api/http';
import { sheetKey } from '../sheet/sheetQuery';

/** A claim as the store holds it. `amount` always has two decimals; `date` is yyyy-MM-dd. */
export type Claim = { id: number; personId: number; amount: string; date: string; note: string };
/** A claim as the form submits it; a null date takes the sheet's today. */
export type ClaimInput = { amount: string; date: string | null; note: string };

// Kept under the sheet's key, so (re-)loading a sheet drops it and re-reads it from the store.
export const claimsKey = (sheetId: string) => [...sheetKey(sheetId), 'claims'] as const;

const base = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}`;

/** Every claim on the sheet, newest first. */
export function useClaims(sheetId: string, user: string, enabled = true) {
  return useQuery({
    queryKey: claimsKey(sheetId),
    queryFn: () => getJson<Claim[]>(`${base(sheetId)}/claims`, user),
    enabled: enabled && sheetId !== '' && user !== '',
  });
}

export function addClaim(sheetId: string, personId: number, input: ClaimInput, user: string) {
  return postJson<Claim>(`${base(sheetId)}/people/${personId}/claims`, input, user);
}

export function updateClaim(sheetId: string, id: number, input: ClaimInput, user: string) {
  return putJson<Claim>(`${base(sheetId)}/claims/${id}`, input, user);
}

/** An amount as a claim takes it: 0.00 or more, with up to two decimals. */
export const AMOUNT = /^\d+(\.\d{1,2})?$/;

/** A two-decimal amount in whole cents, so sums are exact. */
export function toCents(amount: string): number {
  const [whole, frac = ''] = amount.split('.');
  return Number(whole) * 100 + Number(frac.padEnd(2, '0'));
}

/** Whole cents as an amount with two decimals. */
export function formatCents(cents: number): string {
  return `${Math.floor(cents / 100)}.${String(cents % 100).padStart(2, '0')}`;
}

/** The sum of the claims' amounts, with two decimals. */
export function claimed(claims: Claim[]): string {
  return formatCents(claims.reduce((sum, c) => sum + toCents(c.amount), 0));
}
