import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useSubmitMutation } from '../../api/useSubmitMutation';
import { getJson, putJson } from '../../api/http';
import { useCurrentUser } from '../session/session';

/** A user's role on a sheet: a clerk (the default for any name) settles a claim only when its due
 *  is within the clerk limit; a steward settles anything. */
export const ROLES = ['clerk', 'steward'] as const;
export type RoleAssignment = { user: string; role: string };
/** The sheet's settings: the clerk limit with two decimals, null for no limit. */
export type Settings = { clerkLimit: string | null };

/** A clerk limit as entered: a number 0.00 or more with up to two decimals, or blank for none. */
export const LIMIT = /^(\d{1,15}(\.\d{1,2})?)?$/;

const sheetPath = (sheet: string) => `/api/sheets/${encodeURIComponent(sheet)}`;

/** The sheet's role assignments, by user name. */
export function useRoles(sheet: string) {
  return useQuery({
    queryKey: ['roles', sheet],
    queryFn: () => getJson<RoleAssignment[]>(`${sheetPath(sheet)}/roles`),
  });
}

/** Assign a role to a user name. */
export function useSetRole(sheet: string) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: ({ name, role }: { name: string; role: string }) =>
      putJson<RoleAssignment>(`${sheetPath(sheet)}/roles`, { user, name, role }),
    onSuccess: () => client.invalidateQueries({ queryKey: ['roles', sheet] }),
  });
}

/** The sheet's settings. */
export function useSettings(sheet: string) {
  return useQuery({
    queryKey: ['settings', sheet],
    queryFn: () => getJson<Settings>(`${sheetPath(sheet)}/settings`),
  });
}

/** Save the sheet's settings. */
export function useSaveSettings(sheet: string) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: (s: { clerkLimit: string }) => putJson<Settings>(`${sheetPath(sheet)}/settings`, { user, ...s }),
    onSuccess: (saved) => {
      client.setQueryData(['settings', sheet], saved);
      return client.invalidateQueries({ queryKey: ['settings', sheet] });
    },
  });
}
