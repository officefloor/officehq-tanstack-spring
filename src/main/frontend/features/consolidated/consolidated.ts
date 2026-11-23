import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { dueKey } from '../due/due';

/** The consolidated figures over the sheet and all its descendants. */
export type Consolidated = {
  people: number;
  total: string;
  overdueTotal: string;
  /** Per grade, the due-totals of the people on it (retired left out), added up over the tree. */
  grades: Record<string, string>;
  /** Per status, the number of claims in it over the tree. */
  statuses: Record<string, number>;
  /** The number of overdue counted claims over the tree. */
  overdueCount: number;
  /** Settled-total, open-total and cut total, each trimmed once over every person of the tree. */
  settledTotal: string;
  openTotal: string;
  cutTotal: string;
};

/**
 * Query key for the consolidated figures; under dueKey (so under sheetKey), so whatever
 * invalidates what is due, and every re-load, re-reads it.
 */
export const consolidatedKey = (sheet: string) => [...dueKey(sheet), 'consolidated'] as const;

/** The consolidated figures over the sheet and all its descendants, as the server works them out. */
export function useConsolidated(sheet: string) {
  return useQuery({
    queryKey: consolidatedKey(sheet),
    queryFn: () => getJson<Consolidated>(`/api/sheets/${encodeURIComponent(sheet)}/consolidated`),
  });
}
