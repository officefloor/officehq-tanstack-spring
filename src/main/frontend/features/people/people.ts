import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

export const GRADES = ['A', 'B', 'C'] as const;
export type Grade = (typeof GRADES)[number];

/** `version` rises with every saved change; a save carries the version its editor loaded. `retiredFrom` is the
 *  date the person is retired from (null: not retired); a person with one set counts as retired at once. `held`: the
 *  person is on hold, so their OPEN claims count in no live total (their SETTLED ones still do). `patronIds`: the other
 *  people on the sheet this person has named as patrons, in the order named. */
export type Person = {
  id: number;
  name: string;
  grade: Grade;
  version: number;
  retiredFrom: string | null;
  held: boolean;
  patronIds: number[];
};

/** The ids of the people on hold. */
export const heldIds = (people: Person[] | undefined): Set<number> =>
  new Set((people ?? []).filter((p) => p.held).map((p) => p.id));

export const isRetired = (p: Person) => p.retiredFrom !== null;

/** Under ['sheet', id], so loading the sheet re-reads it from the store. */
export const peopleKey = (sheet: string) => ['sheet', sheet, 'people'] as const;

/** The sheet's people, in the order they were added. */
export function usePeople(sheet: string) {
  return useQuery({
    queryKey: peopleKey(sheet),
    queryFn: () => getJson<Person[]>(`/api/sheets/${encodeURIComponent(sheet)}/people`),
  });
}

/** The person whose editor is open (`?person=<id>`), shared by the list and the form. */
export const EDITING_PARAM = 'person';

/** Whether retired people are listed (`?retired=true`); off when the screen is first opened. */
export const SHOW_RETIRED_PARAM = 'retired';
