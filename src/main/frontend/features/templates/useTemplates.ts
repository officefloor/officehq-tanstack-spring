import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** One of the sheet's claim templates: a trimmed name (once per sheet), an amount (two decimals), a note. */
export type TemplateView = { id: number; name: string; amount: string; note: string };

export const templatesKey = (sheetId: string) => ['sheet', sheetId, 'templates'] as const;

// The sheet's claim templates, by name. Keyed under the sheet, so re-loading the sheet re-reads them.
export function useTemplates(sheetId: string) {
  return useQuery({
    queryKey: templatesKey(sheetId),
    queryFn: () => getJson<TemplateView[]>(`/api/sheets/${encodeURIComponent(sheetId)}/templates`),
  });
}
