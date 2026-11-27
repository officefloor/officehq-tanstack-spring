import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { useCurrentSheet } from '../session/session';

// The sheet's void reasons, in the order they were added. While the list is not empty a claim is
// voided only with a reason chosen from it.

export type VoidReasonRow = { id: number; reason: string };

export const voidReasonsKey = (sheet: string) => ['sheet', sheet, 'voidReasons'] as const;

export function useVoidReasons() {
  const [sheet] = useCurrentSheet();
  return useQuery({
    queryKey: voidReasonsKey(sheet),
    queryFn: () => getJson<VoidReasonRow[]>(`/api/sheets/${encodeURIComponent(sheet)}/void-reasons`),
    enabled: sheet !== '',
  });
}
