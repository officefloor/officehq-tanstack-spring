import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** A claim template: a name, an amount (two decimals) and a note. */
export type ClaimTemplate = { name: string; amount: string; note: string };

/** The query key for the sheet's templates; loading the sheet resets everything under ['sheet', id]. */
export const templatesKey = (sheetId: string) => ['sheet', sheetId, 'templates'] as const;

/** The sheet's claim templates, by name. */
export function useTemplates(sheetId: string) {
  return useQuery({
    queryKey: templatesKey(sheetId),
    queryFn: () => getJson<ClaimTemplate[]>(`/api/sheets/${encodeURIComponent(sheetId)}/templates`),
  });
}
