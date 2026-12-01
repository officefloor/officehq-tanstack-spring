import { useMutation, useQuery } from '@tanstack/react-query';
import { getJson, postJson, putJson } from '../../api/http';
import { queryClient } from '../../query/queryClient';

/** A claim as the server reports it; `amount` always has two decimals, `date` is yyyy-MM-dd. */
export type Claim = { id: number; personId: number; amount: string; date: string; note: string };
export type ClaimInput = { amount: string; date: string; note: string };

const sheetPath = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}`;
const claimsKey = (sheetId: string) => ['sheet', sheetId, 'claims'];

/** Every claim on the sheet, newest first, under ['sheet', id, 'claims']. */
export function useClaims(sheetId: string) {
  return useQuery({ queryKey: claimsKey(sheetId), queryFn: () => getJson<Claim[]>(`${sheetPath(sheetId)}/claims`) });
}

/** Add a claim to the person (id null) or save an existing claim. */
export function useSaveClaim(sheetId: string, personId: number) {
  return useMutation({
    mutationFn: ({ id, input }: { id: number | null; input: ClaimInput }) =>
      id === null
        ? postJson<Claim>(`${sheetPath(sheetId)}/people/${personId}/claims`, input)
        : putJson<Claim>(`${sheetPath(sheetId)}/claims/${id}`, input),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
    },
  });
}

/** An amount as a whole number of cents (amounts always come with two decimals). */
function cents(amount: string): number {
  const [whole, frac = ''] = amount.split('.');
  return Number(whole) * 100 + Number(frac.padEnd(2, '0').slice(0, 2));
}

/** The sum of these claims' amounts, with two decimals; summed in whole cents. */
export function claimed(claims: Claim[]): string {
  const total = claims.reduce((sum, c) => sum + cents(c.amount), 0);
  return `${Math.floor(total / 100)}.${String(total % 100).padStart(2, '0')}`;
}
