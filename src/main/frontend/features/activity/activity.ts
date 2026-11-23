import { getJson } from '../../api/http';

/** The sheet's activity: one line "<user> <EVENT> <count>" per user and event, sorted by user then event. */
export function fetchActivity(sheetId: string): Promise<string[]> {
  return getJson<string[]>(`/api/sheets/${encodeURIComponent(sheetId)}/activity`);
}
