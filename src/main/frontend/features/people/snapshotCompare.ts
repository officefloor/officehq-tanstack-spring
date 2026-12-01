import { useMutation } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** The two dates compared: a from-date (blank: the sheet's today) and a to-date (blank: now). */
export type SnapshotDates = { from: string; to: string };

/**
 * Compare two snapshot dates: one line per person in list order, `<name> <then> <now>`, trimmed.
 * Run on demand, so every press re-reads the store.
 */
export function useSnapshotCompare(sheet: string) {
  return useMutation({
    mutationFn: ({ from, to }: SnapshotDates) =>
      getJson<string[]>(
        `/api/sheets/${encodeURIComponent(sheet)}/people/snapshot-compare?from=${encodeURIComponent(from)}&to=${encodeURIComponent(to)}`,
      ),
  });
}
