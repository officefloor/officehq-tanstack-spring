import { getJson } from '../../api/http';

const base = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}`;

/** The sheet's audit lines as the audit file holds them, newest first; with a name, only the lines
 *  about that person (name= or person=, case and surrounding spaces ignored). */
export function fetchAuditLines(sheetId: string, name: string, user: string) {
  const q = name.trim() === '' ? '' : `?name=${encodeURIComponent(name)}`;
  return getJson<string[]>(`${base(sheetId)}/audit${q}`, user);
}

/** A claim's timeline: the audit lines about it as the audit file holds them, newest first. */
export function fetchClaimTimeline(sheetId: string, claimId: number, user: string) {
  return getJson<string[]>(`${base(sheetId)}/claims/${claimId}/timeline`, user);
}

/** The sheet's activity: one "<user> <EVENT> <count>" line per user and event, sorted by user then event. */
export function fetchActivity(sheetId: string, user: string) {
  return getJson<string[]>(`${base(sheetId)}/activity`, user);
}
