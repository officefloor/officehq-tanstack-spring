import { getJson } from '../../api/http';

/** The sheet's duplicate claims: one line "<name> <date> <amount> x<count>" per person, date and amount with two or more claims. */
export function fetchDuplicates(sheetId: string): Promise<string[]> {
  return getJson<string[]>(`/api/sheets/${encodeURIComponent(sheetId)}/duplicates`);
}
