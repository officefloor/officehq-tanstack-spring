import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { useCurrentSheet, useCurrentUser } from '../session/session';

// The role the signed-in user acts in on the active sheet (clerk, steward, viewer or restricted);
// under an as-of date, the role they had then. Kept under the roles' key, so setting a role re-reads it.
const myRoleKey = (sheet: string, user: string) => ['sheet', sheet, 'roles', 'of', user] as const;

export function useMyRole(): string | undefined {
  const [sheet] = useCurrentSheet();
  const [user] = useCurrentUser();
  const role = useQuery({
    queryKey: myRoleKey(sheet, user),
    queryFn: () =>
      getJson<{ user: string; role: string }>(
        `/api/sheets/${encodeURIComponent(sheet)}/roles/of/${encodeURIComponent(user)}`,
      ),
    enabled: sheet !== '' && user !== '',
  });
  return role.data?.role;
}
