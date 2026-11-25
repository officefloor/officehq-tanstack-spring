import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** One of the sheet's claim templates; its amount comes as a two-decimal string ("12.50"). */
export type ClaimTemplate = { id: number; name: string; amount: string; note: string };

export const templatesKey = (sheetId: string) => ['sheet', sheetId, 'templates'] as const;

/** The sheet's claim templates, by name. */
export function useTemplates(sheetId: string) {
  return useQuery({
    queryKey: templatesKey(sheetId),
    queryFn: () => getJson<ClaimTemplate[]>(`/api/sheets/${encodeURIComponent(sheetId)}/templates`),
  });
}
