import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** A claim template: a name, an amount with two decimals and a note. A claim made from it copies its amount and
 *  note as they are then; changing the template later leaves that claim as it is. */
export type Template = { name: string; amount: string; note: string };

/** Under ['sheet', id], so loading the sheet re-reads it from the store. */
export const templatesKey = (sheet: string) => ['sheet', sheet, 'templates'] as const;

/** The sheet's claim templates, by name. */
export function useTemplates(sheet: string) {
  return useQuery({
    queryKey: templatesKey(sheet),
    queryFn: () => getJson<Template[]>(`/api/sheets/${encodeURIComponent(sheet)}/templates`),
  });
}
