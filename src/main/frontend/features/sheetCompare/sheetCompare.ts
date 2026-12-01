import { useMutation } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/**
 * Compare the sheet with another by grade: one line per grade, `<grade> <this> <other>`, each the
 * grade's summary due-total (0.00 for a grade the other sheet has no one on). A sheet that does
 * not exist gives no lines. Run on demand, so every press re-reads the store.
 */
export function useSheetCompare(sheet: string) {
  return useMutation({
    mutationFn: (other: string) =>
      getJson<string[]>(`/api/sheets/${encodeURIComponent(sheet)}/compare?other=${encodeURIComponent(other)}`),
  });
}
