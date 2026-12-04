import { useQuery } from '@tanstack/react-query';
import { getJson, postJson } from '../../api/http';
import { sheetKey } from '../sheet/sheetQuery';
import type { Claim } from '../claims/claimsQuery';

/** A claim template on the sheet: its name (trimmed), the amount (two decimals) and note a claim made from it takes. */
export type ClaimTemplate = { id: number; name: string; amount: string; note: string };

// Kept under the sheet's key, so (re-)loading a sheet drops it and re-reads it from the store.
export const templatesKey = (sheetId: string) => [...sheetKey(sheetId), 'templates'] as const;

const base = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}`;

/** The sheet's templates, by name. */
export function useTemplates(sheetId: string, user: string, enabled = true) {
  return useQuery({
    queryKey: templatesKey(sheetId),
    queryFn: () => getJson<ClaimTemplate[]>(`${base(sheetId)}/templates`, user),
    enabled: enabled && sheetId !== '' && user !== '',
  });
}

/** Save a template (saving a name again replaces it); the server refuses (422) a blank name or a bad amount. */
export function saveTemplate(sheetId: string, input: { name: string; amount: string; note: string }, user: string) {
  return postJson<ClaimTemplate>(`${base(sheetId)}/templates`, input, user);
}

/** Add a DRAFT claim for a person from the named template, by every rule of the claim form. */
export function claimFromTemplate(sheetId: string, personId: number, template: string, user: string) {
  return postJson<Claim>(`${base(sheetId)}/people/${personId}/claims/from-template`, { template }, user);
}
