import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useSubmitMutation } from '../../api/useSubmitMutation';
import { getJson, postJson } from '../../api/http';
import { useCurrentUser } from '../session/session';

/** A claim template: its name, its amount with two decimals and its note. */
export type ClaimTemplate = { name: string; amount: string; note: string };

const sheetPath = (sheet: string) => `/api/sheets/${encodeURIComponent(sheet)}`;

/** The sheet's claim templates, by name. */
export function useClaimTemplates(sheet: string) {
  return useQuery({
    queryKey: ['claim-templates', sheet],
    queryFn: () => getJson<ClaimTemplate[]>(`${sheetPath(sheet)}/claim-templates`),
  });
}

/** Save a template; saving a name again replaces that template. A blank name or an amount the claim
 *  form would refuse is refused. */
export function useSaveClaimTemplate(sheet: string) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: (t: ClaimTemplate) => postJson<ClaimTemplate>(`${sheetPath(sheet)}/claim-templates`, { user, ...t }),
    onSuccess: () => client.invalidateQueries({ queryKey: ['claim-templates', sheet] }),
  });
}

/** Add a DRAFT claim for the person from the named template, as the template is now. */
export function useClaimFromTemplate(sheet: string, personId: number) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: (template: string) =>
      postJson<{ id: number }>(`${sheetPath(sheet)}/people/${personId}/claims/from-template`, { user, template }),
    onSuccess: () => client.invalidateQueries({ queryKey: ['claims', sheet] }),
  });
}
