import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { sheetKey } from '../session/session';

/** Due by claim id, due-total by person id ("n/a" where the grade has no rate), the sheet's due-total, due-total by period. */
export type Dues = {
  claims: Record<string, string>;
  people: Record<string, string>;
  total: string;
  /** Due-total by period name. */
  periods: Record<string, string>;
};

/**
 * Query key for what is due; under sheetKey, so a re-load re-reads it. It depends on claims,
 * people's grades and rates, so every change to those invalidates it.
 */
export const dueKey = (sheet: string) => [...sheetKey(sheet), 'due'] as const;

/** What is due, as the server works it out. */
export function useDues(sheet: string) {
  return useQuery({
    queryKey: dueKey(sheet),
    queryFn: () => getJson<Dues>(`/api/sheets/${encodeURIComponent(sheet)}/due`),
  });
}
