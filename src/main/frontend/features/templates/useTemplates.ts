import { useMutation, useQuery } from '@tanstack/react-query';
import { getJson, postJson } from '../../api/http';
import { queryClient } from '../../query/queryClient';

/** A claim template: a name (at most once on a sheet), an amount (two decimals) and a note. */
export type Template = { name: string; amount: string; note: string };
export type TemplateInput = { name: string; amount: string; note: string };

const sheetPath = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}`;
const templatesKey = (sheetId: string) => ['sheet', sheetId, 'templates'];

/** The sheet's claim templates, by name, under ['sheet', id, 'templates']. */
export function useTemplates(sheetId: string) {
  return useQuery({ queryKey: templatesKey(sheetId), queryFn: () => getJson<Template[]>(`${sheetPath(sheetId)}/templates`) });
}

/** Save a template (a name saved again replaces it); a blank name or an amount the claim form
 *  would refuse (400) is refused. */
export function useSaveTemplate(sheetId: string) {
  return useMutation({
    mutationFn: (input: TemplateInput) => postJson<Template>(`${sheetPath(sheetId)}/templates`, input),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: templatesKey(sheetId) });
    },
  });
}

/** Add a DRAFT claim to a person from a template: its amount and note now, dated as a claim with
 *  no date, under every rule of the claim form. */
export function useClaimFromTemplate(sheetId: string, personId: number) {
  return useMutation({
    mutationFn: (template: string) =>
      postJson<unknown>(`${sheetPath(sheetId)}/people/${personId}/claims/from-template`, { template }),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });
}
