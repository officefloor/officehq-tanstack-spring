import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { sheetKey } from '../session/session';

/** A claim template: a claim added from it takes its amount and note as they stand then. */
export type ClaimTemplate = { name: string; amount: string; note: string };

/** Query key for the sheet's claim templates; under sheetKey, so a re-load re-reads it. */
export const templatesKey = (sheet: string) => [...sheetKey(sheet), 'claim-templates'] as const;

export const templatesPath = (sheet: string) => `/api/sheets/${encodeURIComponent(sheet)}/claim-templates`;

/** The sheet's claim templates, by name. */
export function useTemplates(sheet: string) {
  return useQuery({
    queryKey: templatesKey(sheet),
    queryFn: () => getJson<ClaimTemplate[]>(templatesPath(sheet)),
  });
}
