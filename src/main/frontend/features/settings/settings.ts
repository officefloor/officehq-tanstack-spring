import { useQuery } from '@tanstack/react-query';
import { asUser, getJson, putJson } from '../../api/http';
import { useCurrentUser } from '../session/session';
import { sheetKey, useSheetToday } from '../sheet/sheet';
import type { LateTerms } from '../claims/claims';
import { hundredths } from '../rates/rates';

/** The sheet's settings: the clerk limit with two decimals ("1.50"); null when there is no limit.
 *  The floor with two decimals: every live due is at least it. */
export type Settings = { clerkLimit: string | null; floor: string; terms: number; latePct: string;
  /** The rounding policy date (YYYY-MM-DD); null when blank: the sheet's today. */
  policyDate: string | null;
  /** Period numbering from (YYYY-MM-DD): claims opened on or after it are numbered within their
   *  period; null when blank (off). */
  periodNumberingFrom: string | null;
  /** The terms set per grade, by grade; a grade not in it uses the sheet's terms. */
  gradeTerms: Record<string, number>;
  /** The cap with two decimals: a person's due-total is at most it; null when blank (no cap). */
  cap: string | null };

/** The terms a sheet starts with: a claim's due-by is its date plus this many days. */
export const DEFAULT_TERMS = 14;

/** The late percent a sheet starts with. */
export const DEFAULT_LATE_PCT = '0.00';

/** The floor a sheet starts with. */
export const DEFAULT_FLOOR = '1.00';

/** The role a user name has on the sheet. A name with no role set is a clerk. */
export type Role = { user: string; role: string };

export const ROLES = ['clerk', 'steward'] as const;

/** Under the sheet's key, so loading the sheet re-reads them. */
export const settingsKey = (sheetId: string) => [...sheetKey(sheetId), 'settings'] as const;
export const rolesKey = (sheetId: string) => [...sheetKey(sheetId), 'roles'] as const;

const base = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}`;

export function setClerkLimit(sheetId: string, value: string, user: string): Promise<Settings> {
  return putJson<Settings>(`${base(sheetId)}/settings/clerk-limit`,
    { value: value.trim() === '' ? null : value.trim() }, asUser(user));
}

export function setFloor(sheetId: string, value: string, user: string): Promise<Settings> {
  return putJson<Settings>(`${base(sheetId)}/settings/floor`, { value: value.trim() }, asUser(user));
}

/** Sets the cap; blank clears it (no cap). */
export function setCap(sheetId: string, value: string, user: string): Promise<Settings> {
  return putJson<Settings>(`${base(sheetId)}/settings/cap`,
    { value: value.trim() === '' ? null : value.trim() }, asUser(user));
}

export function setTerms(sheetId: string, value: string, user: string): Promise<Settings> {
  return putJson<Settings>(`${base(sheetId)}/settings/terms`, { value: Number(value.trim()) }, asUser(user));
}

/** Sets a grade's own terms in days. */
export function setGradeTerms(sheetId: string, grade: string, value: string, user: string): Promise<Settings> {
  return putJson<Settings>(`${base(sheetId)}/settings/terms/${encodeURIComponent(grade)}`, { value: Number(value.trim()) }, asUser(user));
}

export function setLatePct(sheetId: string, value: string, user: string): Promise<Settings> {
  return putJson<Settings>(`${base(sheetId)}/settings/late-pct`, { value: value.trim() }, asUser(user));
}

/** Sets the rounding policy date; blank clears it (the sheet's today). */
export function setPolicyDate(sheetId: string, value: string, user: string): Promise<Settings> {
  return putJson<Settings>(`${base(sheetId)}/settings/policy-date`,
    { value: value.trim() === '' ? null : value.trim() }, asUser(user));
}

/** Sets the period-numbering-from date; blank turns period numbering off. */
export function setPeriodNumberingFrom(sheetId: string, value: string, user: string): Promise<Settings> {
  return putJson<Settings>(`${base(sheetId)}/settings/period-numbering-from`,
    { value: value.trim() === '' ? null : value.trim() }, asUser(user));
}

export function setRole(sheetId: string, name: string, role: string, user: string): Promise<Role> {
  return putJson<Role>(`${base(sheetId)}/roles/${encodeURIComponent(name.trim())}`, { role: role.trim() }, asUser(user));
}

export function useSettings(sheetId: string) {
  const [user] = useCurrentUser();
  return useQuery({
    queryKey: settingsKey(sheetId),
    queryFn: () => getJson<Settings>(`${base(sheetId)}/settings`, asUser(user)),
    enabled: sheetId !== '' && user !== '',
  });
}

export function useRoles(sheetId: string) {
  const [user] = useCurrentUser();
  return useQuery({
    queryKey: rolesKey(sheetId),
    queryFn: () => getJson<Role[]>(`${base(sheetId)}/roles`, asUser(user)),
    enabled: sheetId !== '' && user !== '',
  });
}

/** The sheet's floor in cents (the starting floor until the settings are read). */
export function useFloorCents(sheetId: string): bigint {
  return hundredths(useSettings(sheetId).data?.floor ?? DEFAULT_FLOOR);
}

/** The sheet's cap in cents; undefined when there is none. */
export function useCapCents(sheetId: string): bigint | undefined {
  const cap = useSettings(sheetId).data?.cap;
  return cap == null ? undefined : hundredths(cap);
}

/** What an OPEN claim's late charge depends on: the sheet's today and the late percent
 *  in hundredths (the starting values until the settings are read); and the rounding policy date
 *  in force (blank: the sheet's today). */
export function useLateTerms(sheetId: string): LateTerms {
  const settings = useSettings(sheetId).data;
  const today = useSheetToday();
  return {
    today,
    pct: hundredths(settings?.latePct ?? DEFAULT_LATE_PCT),
    policyDate: settings?.policyDate ?? today,
  };
}

/** The role a user name has: clerk unless set otherwise. */
export function roleOf(roles: Role[] | undefined, name: string): string {
  return roles?.find((r) => r.user === name)?.role ?? 'clerk';
}
