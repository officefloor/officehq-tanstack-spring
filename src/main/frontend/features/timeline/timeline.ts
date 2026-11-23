import { getJson } from '../../api/http';

/** A claim's timeline: the audit lines about it, newest first, each as the audit file holds it —
 *  those carrying its number, or for a claim with no number those naming its person, amount and
 *  date together. */
export function fetchClaimTimeline(sheetId: string, claimId: number): Promise<string[]> {
  return getJson<string[]>(`/api/sheets/${encodeURIComponent(sheetId)}/claims/${claimId}/timeline`);
}
