import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** One of the sheet's void reasons. */
export type VoidReasonEntry = { id: number; reason: string };

export const voidReasonsKey = (sheetId: string) => ['sheet', sheetId, 'void-reasons'] as const;

/** The sheet's void reasons, in the order they were added. */
export function useVoidReasons(sheetId: string) {
  return useQuery({
    queryKey: voidReasonsKey(sheetId),
    queryFn: () => getJson<VoidReasonEntry[]>(`/api/sheets/${encodeURIComponent(sheetId)}/void-reasons`),
  });
}
