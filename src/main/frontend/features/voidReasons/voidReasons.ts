import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useSubmitMutation } from '../../api/useSubmitMutation';
import { getJson, postJson } from '../../api/http';
import { useCurrentUser } from '../session/session';

const voidReasonsPath = (sheet: string) => `/api/sheets/${encodeURIComponent(sheet)}/void-reasons`;

/** The sheet's void reasons, in the order they were added. While there are any, a void needs one. */
export function useVoidReasons(sheet: string) {
  return useQuery({
    queryKey: ['void-reasons', sheet],
    queryFn: () => getJson<string[]>(voidReasonsPath(sheet)),
  });
}

/** Add a reason (trimmed) to the sheet's list; a blank one or one already on it is refused. */
export function useAddVoidReason(sheet: string) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: (reason: string) => postJson<{ reason: string }>(voidReasonsPath(sheet), { user, reason }),
    onSuccess: () => client.invalidateQueries({ queryKey: ['void-reasons', sheet] }),
  });
}
