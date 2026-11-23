import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** One reason on the sheet's list of void reasons. */
export type VoidReason = { reason: string };

/** The query key for the sheet's void reasons; loading the sheet resets everything under ['sheet', id]. */
export const voidReasonsKey = (sheetId: string) => ['sheet', sheetId, 'void-reasons'] as const;

/** The sheet's void reasons, in the order they were added. While the list is not empty, a claim is
 *  voided with one of them. */
export function useVoidReasons(sheetId: string) {
  return useQuery({
    queryKey: voidReasonsKey(sheetId),
    queryFn: () => getJson<VoidReason[]>(`/api/sheets/${encodeURIComponent(sheetId)}/void-reasons`),
  });
}
