import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** One patron link: the person (`personId`) has named another person (`patronId`) as a patron, who
 *  carries `share` (two decimals) of the person's 100.00. */
export type PatronLink = { personId: number; patronId: number; share: string };

/** The query key for the sheet's patron links; loading the sheet resets everything under ['sheet', id]. */
export const patronsKey = (sheetId: string) => ['sheet', sheetId, 'patrons'] as const;

/** Every patron link on the sheet, in the order they were named. */
export function usePatrons(sheetId: string) {
  return useQuery({
    queryKey: patronsKey(sheetId),
    queryFn: () => getJson<PatronLink[]>(`/api/sheets/${encodeURIComponent(sheetId)}/patrons`),
  });
}
