import { asUser, getJson } from '../../api/http';

/** The sheet's audit lines as the audit file holds them, newest first. With a name, only the
 *  lines about that person (name=… or person=…, case and surrounding spaces ignored). */
export function fetchAuditLines(sheetId: string, name: string, user: string): Promise<string[]> {
  const q = name.trim() === '' ? '' : `?name=${encodeURIComponent(name.trim())}`;
  return getJson<string[]>(`/api/sheets/${encodeURIComponent(sheetId)}/audit${q}`, asUser(user));
}
