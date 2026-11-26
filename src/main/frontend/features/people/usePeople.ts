import { queryOptions, useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

export type Grade = 'A' | 'B' | 'C';
export const GRADES: Grade[] = ['A', 'B', 'C'];
// `version` is raised each time the person is saved; an editor sends back the one it loaded.
// `retired` is true as soon as a retirement date (`retiredFrom`) is set, whatever the date.
// `grade` is the grade in force on the sheet's today; `grades` is every grade recorded, each in
// force from its `from` (null: the beginning of time) until the next.
export type PersonView = {
  id: number;
  name: string;
  grade: Grade;
  grades: { from: string | null; grade: Grade }[];
  version: number;
  retired: boolean;
  retiredFrom: string | null;
  /** On hold: the person's open (OPEN or PENDING) claims count in no live total (their SETTLED ones still do). */
  held: boolean;
  /** The ids of the people this person has named as patrons, in the order they were named. */
  patronIds: number[];
};

/** The person's grade in force on the date (an ISO date): the latest recorded on or before it. */
export function gradeOn(person: PersonView, date: string): Grade {
  let best: { from: string | null; grade: Grade } | undefined;
  for (const g of person.grades) {
    if (g.from !== null && g.from > date) continue;
    if (!best || (g.from !== null && (best.from === null || g.from > best.from))) best = g;
  }
  return best?.grade ?? person.grade;
}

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
