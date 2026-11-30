import { useMutation } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** A person found over the sheet's tree: their sheet, name, grade in force on
 *  their sheet's today (null: none) and due-total ('n/a' when none). */
export type Found = { sheet: string; name: string; grade: string | null; dueTotal: string };

/**
 * Search the sheet and every other sheet of its tree for people whose name or an alias contains
 * the text (case ignored): this sheet's people first in list order, then the other sheets' by
 * sheet id. Run on demand, so every press re-reads the store.
 */
export function useTreeSearch(sheet: string) {
  return useMutation({
    mutationFn: (text: string) =>
      getJson<Found[]>(`/api/sheets/${encodeURIComponent(sheet)}/tree-search?q=${encodeURIComponent(text)}`),
  });
}
