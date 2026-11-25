import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

export type Grade = 'A' | 'B' | 'C';
export const GRADES: Grade[] = ['A', 'B', 'C'];

/**
 * A person; `version` goes up with each save, and an editor sends back the one it loaded. A person
 * with a `retiredFrom` date is retired at once, whatever the date. While `held`, their OPEN claims
 * count in no live total.
 */
export type Person = { id: number; name: string; grade: Grade; version: number; retired: boolean; retiredFrom: string | null; held: boolean };

export const peopleKey = (sheetId: string) => ['sheet', sheetId, 'people'] as const;

/** The people on the sheet, in the order they were added. */
export function usePeople(sheetId: string) {
  return useQuery({
    queryKey: peopleKey(sheetId),
    queryFn: () => getJson<Person[]>(`/api/sheets/${encodeURIComponent(sheetId)}/people`),
  });
}
