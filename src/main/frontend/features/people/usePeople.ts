import { queryOptions, useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

export type Grade = 'A' | 'B' | 'C';
export const GRADES: Grade[] = ['A', 'B', 'C'];
// `version` is raised each time the person is saved; an editor sends back the one it loaded.
// `retired` is true as soon as a retirement date (`retiredFrom`) is set, whatever the date.
export type PersonView = {
  id: number;
  name: string;
  grade: Grade;
  version: number;
  retired: boolean;
  retiredFrom: string | null;
  /** On hold: the person's OPEN claims count in no live total (their SETTLED ones still do). */
  held: boolean;
  /** The ids of the people this person has named as patrons, in the order they were named. */
  patronIds: number[];
};

/** The ids of the people on hold, for deciding which claims count. */
export function heldIds(people: PersonView[] | undefined): ReadonlySet<number> {
  return new Set((people ?? []).filter((p) => p.held).map((p) => p.id));
}

export const peopleKey = (sheetId: string) => ['sheet', sheetId, 'people'] as const;

// The sheet's people, in the order they were added, as the store holds them. Keyed under the
// sheet, so re-loading the sheet re-reads them.
export const peopleQuery = (sheetId: string) =>
  queryOptions({
    queryKey: peopleKey(sheetId),
    queryFn: () => getJson<PersonView[]>(`/api/sheets/${encodeURIComponent(sheetId)}/people`),
  });

export function usePeople(sheetId: string) {
  return useQuery(peopleQuery(sheetId));
}
