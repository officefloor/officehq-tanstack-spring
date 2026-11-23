import { getJson } from '../../api/http';

/** The sheet's audit lines exactly as the audit file holds them, newest first; with a name, only
 *  the lines carrying name=<it> or person=<it> (case and surrounding spaces ignored). */
export function fetchAuditLines(sheetId: string, name: string): Promise<string[]> {
  return getJson<string[]>(
    `/api/sheets/${encodeURIComponent(sheetId)}/audit?name=${encodeURIComponent(name)}`,
  );
}
