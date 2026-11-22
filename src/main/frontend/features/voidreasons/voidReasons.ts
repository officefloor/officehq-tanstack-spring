import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { sheetKey } from '../session/session';

/** Query key for the sheet's void reasons; under sheetKey, so a re-load re-reads it. */
export const voidReasonsKey = (sheet: string) => [...sheetKey(sheet), 'void-reasons'] as const;

export const voidReasonsPath = (sheet: string) => `/api/sheets/${encodeURIComponent(sheet)}/void-reasons`;

/** The sheet's void reasons, in the order they were added. While the list is not empty, a void names one of them. */
export function useVoidReasons(sheet: string) {
  return useQuery({
    queryKey: voidReasonsKey(sheet),
    queryFn: () => getJson<string[]>(voidReasonsPath(sheet)),
  });
}
