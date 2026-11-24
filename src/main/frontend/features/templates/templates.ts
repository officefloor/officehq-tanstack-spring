import { useQuery } from '@tanstack/react-query';
import { asUser, getJson, postJson } from '../../api/http';
import { useCurrentUser } from '../session/session';
import { sheetKey } from '../sheet/sheet';
import type { Claim } from '../claims/claims';

/** One of the sheet's claim templates: a trimmed name (once per sheet) and the amount (two
 *  decimals) and note a claim made from it takes at that moment. */
export type ClaimTemplate = { id: number; name: string; amount: string; note: string };

/** What the template form submits. */
export type TemplateInput = { name: string; amount: string; note: string };

/** Under the sheet's key, so loading the sheet re-reads its templates. */
export const templatesKey = (sheetId: string) => [...sheetKey(sheetId), 'templates'] as const;

const sheetBase = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}`;

/** Saves a template, replacing one of the same name; the server refuses a blank name and an amount
 *  the claim form would refuse. */
export function saveTemplate(sheetId: string, t: TemplateInput, user: string): Promise<ClaimTemplate> {
  return postJson<ClaimTemplate>(`${sheetBase(sheetId)}/templates`,
    { name: t.name, amount: t.amount.trim() === '' ? null : t.amount.trim(), note: t.note }, asUser(user));
}

/** Adds a DRAFT claim for the person from the named template, as the template is now. */
export function addClaimFromTemplate(sheetId: string, personId: number, name: string, user: string): Promise<Claim> {
  return postJson<Claim>(`${sheetBase(sheetId)}/people/${personId}/claims/from-template`, { name }, asUser(user));
}

/** The sheet's templates in name order. */
export function useTemplates(sheetId: string) {
  const [user] = useCurrentUser();
  return useQuery({
    queryKey: templatesKey(sheetId),
    queryFn: () => getJson<ClaimTemplate[]>(`${sheetBase(sheetId)}/templates`, asUser(user)),
    enabled: sheetId !== '' && user !== '',
  });
}
