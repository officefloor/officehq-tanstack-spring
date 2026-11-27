import { getJson } from '../../api/http';

/** One policy version: its number, from-date (YYYY-MM-DD; null: in force always), the setting it changed,
 *  the value given, and how many of the sheet's claims have it as their policy version. */
export type PolicyVersionView = { number: number; from: string | null; key: string; value: string; claims: number };

/** The sheet's policy versions, oldest first, as the store holds them now. */
export function fetchPolicyVersions(sheetId: string) {
  return getJson<PolicyVersionView[]>(`/api/sheets/${encodeURIComponent(sheetId)}/policy-versions`);
}

/** A version's line: "<version> <from or start> <key>=<value> <claims>". */
export function policyLine(v: PolicyVersionView): string {
  return `${v.number} ${v.from ?? 'start'} ${v.key}=${v.value} ${v.claims}`;
}
