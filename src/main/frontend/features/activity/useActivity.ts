import { useMutation } from '@tanstack/react-query';
import { getJson } from '../../api/http';

const activityPath = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}/activity`;

/**
 * Read the sheet's activity — "<user> <EVENT> <count>" per user and event, sorted by user then
 * event — from the audit file as it is now. Run on demand (the show button), so each press re-reads it.
 */
export function useActivity(sheetId: string) {
  return useMutation({ mutationFn: () => getJson<string[]>(activityPath(sheetId)) });
}
