import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** One of the sheet's void reasons: a trimmed text, at most once per sheet. */
export type VoidReasonView = { id: number; reason: string };

export const voidReasonsKey = (sheetId: string) => ['sheet', sheetId, 'void-reasons'] as const;

// The sheet's void reasons, in the order they were added. Keyed under the sheet, so re-loading the
// sheet re-reads them.
export function useVoidReasons(sheetId: string) {
  return useQuery({
    queryKey: voidReasonsKey(sheetId),
    queryFn: () => getJson<VoidReasonView[]>(`/api/sheets/${encodeURIComponent(sheetId)}/void-reasons`),
  });
}
