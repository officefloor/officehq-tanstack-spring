import { useQuery } from '@tanstack/react-query';
import { asUser, getJson, postJson, putJson } from '../../api/http';
import { useCurrentUser } from '../session/session';
import { sheetKey } from '../sheet/sheet';

/** A claim as the store holds it: the amount with two decimals, the date as YYYY-MM-DD. */
export type Claim = { id: number; personId: number; amount: string; date: string; note: string };
/** What the claim form submits; a blank date takes the sheet's today (decided by the server). */
export type ClaimInput = { amount: string; date: string; note: string };

/** Under the sheet's key, so loading the sheet re-reads its claims. */
export const claimsKey = (sheetId: string) => [...sheetKey(sheetId), 'claims'] as const;

const sheetBase = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}`;

const body = (c: ClaimInput) => ({
  amount: c.amount.trim() === '' ? null : c.amount.trim(),
  date: c.date.trim() === '' ? null : c.date.trim(),
  note: c.note,
});

export function addClaim(sheetId: string, personId: number, c: ClaimInput, user: string): Promise<Claim> {
  return postJson<Claim>(`${sheetBase(sheetId)}/people/${personId}/claims`, body(c), asUser(user));
}

export function updateClaim(sheetId: string, id: number, c: ClaimInput, user: string): Promise<Claim> {
  return putJson<Claim>(`${sheetBase(sheetId)}/claims/${id}`, body(c), asUser(user));
}

/** Every claim on the sheet, newest first. */
export function useClaims(sheetId: string) {
  const [user] = useCurrentUser();
  return useQuery({
    queryKey: claimsKey(sheetId),
    queryFn: () => getJson<Claim[]>(`${sheetBase(sheetId)}/claims`, asUser(user)),
    enabled: sheetId !== '' && user !== '',
  });
}

/** An amount ("12.34") in whole cents, so sums are exact. */
function cents(amount: string): number {
  return Math.round(Number(amount) * 100);
}

/** The sum of these claims' amounts, with two decimals. */
export function claimed(claims: Claim[]): string {
  return (claims.reduce((sum, c) => sum + cents(c.amount), 0) / 100).toFixed(2);
}
