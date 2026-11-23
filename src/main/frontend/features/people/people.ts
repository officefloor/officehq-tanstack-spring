import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** `version` counts the person's saves; an edit sends the version it loaded. `retiredFrom` is the
 *  date the person is retired from (null while not retired); a date set means retired at once. */
export type Person = {
  id: number;
  name: string;
  grade: string;
  version: number;
  retired: boolean;
  retiredFrom: string | null;
  /** Whether the person is on hold: their OPEN claims then count in no live total. */
  held: boolean;
};

/** The search-param key of the "show retired" toggle: off unless set; loading a sheet leaves it. */
export const SHOW_RETIRED = 'showRetired';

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
