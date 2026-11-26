import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/**
 * A user name's role on the sheet; a name with none listed is a clerk. A viewer sees everything and
 * may change nothing. A restricted user is a clerk whose people list shows only the people of the
 * crews they lead or belong to, and themselves.
 */
export type RoleEntry = { user: string; role: 'clerk' | 'steward' | 'viewer' | 'restricted' };

export const ROLES = ['clerk', 'steward', 'viewer', 'restricted'] as const;

export const rolesKey = (sheetId: string) => ['sheet', sheetId, 'roles'] as const;

/** The roles given on the sheet, by user name. */
export function useRoles(sheetId: string) {
  return useQuery({
    queryKey: rolesKey(sheetId),
    queryFn: () => getJson<RoleEntry[]>(`/api/sheets/${encodeURIComponent(sheetId)}/roles`),
  });
}

/** A steward's delegation of the steward role to a user, from a from-date to a to-date, inclusive. */
export type DelegationEntry = { id: number; user: string; delegator: string; from: string; to: string };

export const delegationsKey = (sheetId: string) => ['sheet', sheetId, 'delegations'] as const;

/** The sheet's delegations, oldest first. */
export function useDelegations(sheetId: string) {
  return useQuery({
    queryKey: delegationsKey(sheetId),
    queryFn: () => getJson<DelegationEntry[]>(`/api/sheets/${encodeURIComponent(sheetId)}/delegations`),
  });
}

/**
 * Whether `user` may change nothing on the sheet as a viewer on `today`: given the viewer role and
 * not acting as a steward under a delegation that covers today (as the server judges it).
 */
export function isViewerOn(roles: RoleEntry[], delegations: DelegationEntry[], user: string, today: string | undefined): boolean {
  const me = user.trim();
  if (!roles.some((r) => r.user === me && r.role === 'viewer')) return false;
  return !(today !== undefined && delegations.some((d) => d.user === me && d.from <= today && today <= d.to));
}

/**
 * Whether `user` acts as a steward on the sheet on `today`: given the steward role, or under a
 * delegation that covers today (as the server judges it).
 */
export function isStewardOn(roles: RoleEntry[], delegations: DelegationEntry[], user: string, today: string | undefined): boolean {
  const me = user.trim();
  if (roles.some((r) => r.user === me && r.role === 'steward')) return true;
  return today !== undefined && delegations.some((d) => d.user === me && d.from <= today && today <= d.to);
}

/**
 * Whether `user` is restricted on the sheet on `today`: given the restricted role and not acting as a
 * steward under a delegation that covers today (as the server judges it).
 */
export function isRestrictedOn(roles: RoleEntry[], delegations: DelegationEntry[], user: string, today: string | undefined): boolean {
  const me = user.trim();
  if (!roles.some((r) => r.user === me && r.role === 'restricted')) return false;
  return !(today !== undefined && delegations.some((d) => d.user === me && d.from <= today && today <= d.to));
}
