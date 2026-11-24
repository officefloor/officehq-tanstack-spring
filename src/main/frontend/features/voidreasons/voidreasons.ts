import { useQuery } from '@tanstack/react-query';
import { asUser, getJson, postJson } from '../../api/http';
import { useCurrentUser } from '../session/session';
import { sheetKey } from '../sheet/sheet';

/** One of the sheet's void reasons: trimmed text, at most once per sheet. While the list is not
 *  empty, a claim is voided only with a reason chosen from it. */
export type VoidReason = { id: number; reason: string };

/** Under the sheet's key, so loading the sheet re-reads its void reasons. */
export const voidReasonsKey = (sheetId: string) => [...sheetKey(sheetId), 'void-reasons'] as const;

const base = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}/void-reasons`;

/** Adds a void reason; the server trims it and refuses a blank one and one already on the list. */
export function addVoidReason(sheetId: string, reason: string, user: string): Promise<VoidReason> {
  return postJson<VoidReason>(base(sheetId), { reason }, asUser(user));
}

/** The sheet's void reasons in the order they were added. */
export function useVoidReasons(sheetId: string) {
  const [user] = useCurrentUser();
  return useQuery({
    queryKey: voidReasonsKey(sheetId),
    queryFn: () => getJson<VoidReason[]>(base(sheetId), asUser(user)),
    enabled: sheetId !== '' && user !== '',
  });
}
