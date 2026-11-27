import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** A user name given a role on the sheet; any name without one is a clerk. */
export type RoleView = { name: string; role: 'clerk' | 'steward' | 'viewer' | 'restricted' };

/** The sheet's settings; `clerkLimit` has two decimals, or is null for no limit; `floor` has two decimals; `terms` is a number of days; `latePct` has two decimals; `policyDate` is null when blank (the sheet's today); `periodNumberingFrom` is null when blank (off); `entryDate` is null when blank (off: the sheet's today); `termsA`, `termsB` and `termsC` are a grade's own terms in days, null when it uses the sheet's terms; `cap` has two decimals, or is null for no cap; `proofThreshold` has two decimals, or is null for none; `permOpen` .. `permReopen` are the roles that may take each action, comma separated, or null for the standing rule; `graceDays` is a whole number of days, or null when off; `pot` has two decimals, or is null for none (not dated); `noteThreshold` has two decimals, or is null for none; `graceA`, `graceB` and `graceC` are a grade's grace days, null when it has none; `proofThresholdA`, `proofThresholdB` and `proofThresholdC` are a grade's own proof threshold with two decimals, null when it uses the sheet's; `parent` is the parent sheet's id, or null for none (not dated); `fiscalStartMonth` is the fiscal year's start month, 1 to 12 (1 unless set; not dated); `alertThreshold` has two decimals, or is null when off (not dated); `rounding` is half-up or half-even, or null for none (claims round by the policy date); `reviewThreshold` has two decimals, or is null for none; `escalateAfter` is a whole number of days, or null when off (not dated); `reviewSla` is a whole number of days, or null for none (not dated); `pendingSla` is a whole number of days, or null for none (not dated); `maxOpen` is the most OPEN or PENDING claims a person may have, or null for none (not dated); `scoreMid` and `scoreHigh` are the score thresholds, whole numbers, or null when blank (not dated); `scoreLog` is on, or null when blank (not dated); `proofKinds` is a comma separated list of proof kinds (receipt, photo), or null for none (not dated); `defaultGrade` is the grade a new person takes when none is given (A, B or C), or null for A (not dated); `clerkLimitA`, `clerkLimitB` and `clerkLimitC` are a grade's own clerk limit with two decimals, null when it uses the sheet's; `policyVersions` is the from-date (YYYY-MM-DD) of each policy version in the order made, null for none (in force always), so the current version number is its length. */
export type SettingsView = { history: DatedValue[]; clerkLimit: string | null; floor: string; terms: number; latePct: string; policyDate: string | null; periodNumberingFrom: string | null; termsA: number | null; termsB: number | null; termsC: number | null; cap: string | null; proofThreshold: string | null; permOpen: string | null; permSettle: string | null; permVoid: string | null; permReassign: string | null; permClose: string | null; permReopen: string | null; permToday: string | null; graceDays: number | null; pot: string | null; noteThreshold: string | null; entryDate: string | null; graceA: number | null; graceB: number | null; graceC: number | null; proofThresholdA: string | null; proofThresholdB: string | null; proofThresholdC: string | null; parent: string | null; fiscalStartMonth: number; alertThreshold: string | null; rounding: string | null; reviewThreshold: string | null; escalateAfter: number | null; reviewSla: number | null; pendingSla: number | null; maxOpen: number | null; scoreLog: string | null; scoreMid: number | null; scoreHigh: number | null; proofKinds: string | null; defaultGrade: string | null; clerkLimitA: string | null; clerkLimitB: string | null; clerkLimitC: string | null; policyVersions: (string | null)[] };

/** One recorded value of a dated setting (floor, late-pct, terms, terms-A/B/C, clerk-limit, cap): in force from
 *  its from-date (YYYY-MM-DD) until the key's next later one; a null value records none. */
export type DatedValue = { key: string; from: string; value: string | null };

/** The value of a dated setting in force on the date: the latest from-date on or before it, else `start`. */
export function settingOn(history: DatedValue[] | undefined, key: string, date: string, start: string | null): string | null {
  let best: DatedValue | undefined;
  for (const h of history ?? []) {
    if (h.key === key && h.from <= date && (best === undefined || h.from > best.from)) best = h;
  }
  return best !== undefined ? best.value : start;
}

/** The policy version in force on the date: how many versions have a from-date on or before it (one with no from-date counts always). */
export function policyVersionOn(versions: (string | null)[] | undefined, date: string): number {
  return (versions ?? []).filter((from) => from === null || from <= date).length;
}

/** A delegation of the steward role to `name` by the steward `by`, from `from` to `to` (YYYY-MM-DD, inclusive). */
export type DelegationView = { id: number; name: string; by: string; from: string; to: string };

export const delegationsKey = (sheetId: string) => ['sheet', sheetId, 'delegations'] as const;

export function useDelegations(sheetId: string) {
  return useQuery({
    queryKey: delegationsKey(sheetId),
    queryFn: () => getJson<DelegationView[]>(`/api/sheets/${encodeURIComponent(sheetId)}/delegations`),
  });
}

export const rolesKey = (sheetId: string) => ['sheet', sheetId, 'roles'] as const;
export const settingsKey = (sheetId: string) => ['sheet', sheetId, 'settings'] as const;

// Keyed under the sheet, so re-loading the sheet re-reads them.
export function useRoles(sheetId: string) {
  return useQuery({
    queryKey: rolesKey(sheetId),
    queryFn: () => getJson<RoleView[]>(`/api/sheets/${encodeURIComponent(sheetId)}/roles`),
  });
}

export function useSettings(sheetId: string) {
  return useQuery({
    queryKey: settingsKey(sheetId),
    queryFn: () => getJson<SettingsView>(`/api/sheets/${encodeURIComponent(sheetId)}/settings`),
  });
}
