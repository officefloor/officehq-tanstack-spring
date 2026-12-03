import { useMutation, useQuery } from '@tanstack/react-query';
import { getJson, postJson } from '../../api/http';
import { queryClient } from '../../query/queryClient';

/** A void reason on the sheet's list: a trimmed text, each at most once. */
export type VoidReason = { reason: string };

const reasonsPath = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}/void-reasons`;
const reasonsKey = (sheetId: string) => ['sheet', sheetId, 'void-reasons'];

/** The sheet's void reasons, in the order they were added, under ['sheet', id, 'void-reasons']. */
export function useVoidReasons(sheetId: string) {
  return useQuery({ queryKey: reasonsKey(sheetId), queryFn: () => getJson<VoidReason[]>(reasonsPath(sheetId)) });
}

/** Add a void reason; a blank one (400) or one already on the list (409) is refused. */
export function useAddVoidReason(sheetId: string) {
  return useMutation({
    mutationFn: (reason: string) => postJson<VoidReason>(reasonsPath(sheetId), { reason }),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: reasonsKey(sheetId) });
    },
  });
}
