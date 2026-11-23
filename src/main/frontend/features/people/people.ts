import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

export type Person = { id: number; name: string; grade: string };

export const GRADES = ['A', 'B', 'C'] as const;

/** The query key for the sheet's people; loading the sheet resets everything under ['sheet', id]. */
export const peopleKey = (sheetId: string) => ['sheet', sheetId, 'people'] as const;

/** The sheet's people, in the order they were added. */
export function usePeople(sheetId: string) {
  return useQuery({
    queryKey: peopleKey(sheetId),
    queryFn: () => getJson<Person[]>(`/api/sheets/${encodeURIComponent(sheetId)}/people`),
  });
}
