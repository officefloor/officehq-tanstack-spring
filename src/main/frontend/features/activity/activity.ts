import { asUser, getJson } from '../../api/http';

/** The sheet's activity lines: `<user> <EVENT> <count>`, sorted by user then event. */
export function fetchActivity(sheetId: string, user: string): Promise<string[]> {
  return getJson<string[]>(`/api/sheets/${encodeURIComponent(sheetId)}/activity`, asUser(user));
}
