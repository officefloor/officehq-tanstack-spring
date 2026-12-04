import { useQuery } from '@tanstack/react-query';
import { getJson, postJson } from '../../api/http';
import { sheetKey } from '../sheet/sheetQuery';

/** A reason on the sheet's list (trimmed) that a claim may be voided with. While the list is not
 *  empty, a void needs one of them. */
export type VoidReason = { id: number; reason: string };

// Kept under the sheet's key, so (re-)loading a sheet drops it and re-reads it from the store.
export const voidReasonsKey = (sheetId: string) => [...sheetKey(sheetId), 'void-reasons'] as const;

const base = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}/void-reasons`;

/** The sheet's void reasons, in the order they were added. */
export function useVoidReasons(sheetId: string, user: string, enabled = true) {
  return useQuery({
    queryKey: voidReasonsKey(sheetId),
    queryFn: () => getJson<VoidReason[]>(base(sheetId), user),
    enabled: enabled && sheetId !== '' && user !== '',
  });
}

/** Add a void reason; the server refuses (422) a blank one and (409) one already on the list. */
export function addVoidReason(sheetId: string, reason: string, user: string) {
  return postJson<VoidReason>(base(sheetId), { reason }, user);
}
