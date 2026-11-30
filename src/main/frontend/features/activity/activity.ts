import { useMutation } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/**
 * Read the sheet's activity from the audit file: one line "<user> <EVENT> <count>" per user and
 * event, sorted by user then event. Run on demand, so every press re-reads the file.
 */
export function useActivity(sheet: string) {
  return useMutation({
    mutationFn: () => getJson<string[]>(`/api/sheets/${encodeURIComponent(sheet)}/activity`),
  });
}
