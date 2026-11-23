import { getJson } from '../../api/http';

/** Compare two snapshot dates: one line "<name> <then> <now>" per person in list order, trimmed.
 *  A blank to-date compares with each person's due-total now. */
export function fetchSnapshotCompare(sheetId: string, from: string, to: string): Promise<string[]> {
  const params = new URLSearchParams();
  if (from.trim() !== '') params.set('from', from.trim());
  if (to.trim() !== '') params.set('to', to.trim());
  return getJson<string[]>(`/api/sheets/${encodeURIComponent(sheetId)}/snapshot-compare?${params.toString()}`);
}
