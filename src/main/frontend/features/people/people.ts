import { useQuery } from '@tanstack/react-query';
import type { QueryClient } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { sheetKey } from '../session/session';
import { asFlag, asString, useSearchParam } from '../../url/useSearchParam';

/** The built-in grades every sheet has; a sheet may add more (see useSheetGrades in grades). */
export const GRADES = ['A', 'B', 'C'] as const;
/** A grade code: one to three capital letters. */
export type Grade = string;
/** `terms`: the person's own terms in days in force on the sheet's today, null for none. `contact`: trimmed and lower-cased, null for none. `tags`: trimmed, lower-cased, without repeats, sorted. `aliases`: other names the person is found by, sorted as names are compared. `clashing`: the name or an alias is already a name or alias on another sheet of the sheet's tree (its ancestors and descendants); such a person cannot be edited until renamed out of the clash. `origin`: the sheet a transferred person came from, null for anyone else. `retiredFrom` set (whatever the date) means the person is retired; `held`: has any hold; `holds`: each from a date to an optional to-date (inclusive), its claims still count in every total; held on the sheet's today, the person gets no pool cut. `flag`: the reason the person is flagged while the flag is in force on the sheet's today, else blank. `approver`: the user who may approve or reject the person's PENDING claims as a steward may, blank for none. `grades`: the grades given since the first, each with its from-date. */
export type Person = { id: number; name: string; grade: Grade; version: number; retiredFrom: string | null; held: boolean; holds: Hold[]; terms: number | null; contact: string | null; aliases: string[]; clashing: boolean; origin: string | null; pastRetirements: Retirement[]; tags: string[]; flag: string; approver: string; grades: GradeFrom[] };
/** A grade recorded since the person's first: the date it is in force from, and the grade (oldest first). */
export type GradeFrom = { from: string; grade: Grade };
/** A past retirement: from its from-date to the day the person was unretired. */
/** A person's name as the screen shows it: "<name> (<grade in force on the sheet's today>)". */
export const nameWithGrade = (name: string, grade: string) => `${name} (${grade})`;

export type Retirement = { from: string; to: string };
export type Hold = { from: string; to: string | null };

/** Query key for the sheet's people; under sheetKey, so a re-load re-reads it. */
export const peopleKey = (sheet: string) => [...sheetKey(sheet), 'people'] as const;

/**
 * The people this screen has added to the sheet since it was loaded (by person id). A restricted
 * user still sees the people they have just added, until the sheet is re-loaded; held under
 * sheetKey, so a (re-)load forgets it.
 */
export const addedHereKey = (sheet: string) => [...sheetKey(sheet), 'added-here'] as const;

/** The ids of the people this screen has added since the sheet was loaded. */
export function useAddedHere(sheet: string) {
  return useQuery({
    queryKey: addedHereKey(sheet),
    queryFn: () => [] as number[],
    staleTime: Infinity,
    gcTime: Infinity,
  });
}

/** Note that this screen added the person, before the people list is re-read. */
export function noteAddedHere(queryClient: QueryClient, sheet: string, personId: number) {
  queryClient.setQueryData<number[]>(addedHereKey(sheet), (ids) => [...(ids ?? []), personId]);
}

export const peoplePath = (sheet: string) => `/api/sheets/${encodeURIComponent(sheet)}/people`;

/** The sheet's people, in list order (by their position). */
export function usePeople(sheet: string) {
  return useQuery({
    queryKey: peopleKey(sheet),
    queryFn: () => getJson<Person[]>(peoplePath(sheet)),
  });
}

/** The id of the person whose editor is open (`person` in the URL), '' when none. */
export const useEditingPerson = () => useSearchParam('person', asString);

/** Whether retired people are listed (`retired` in the URL): off until turned on, kept across sheet loads. */
export const useShowRetired = () => useSearchParam('retired', asFlag);

export const SORT_KEYS = ['added', 'name', 'grade', 'due-total'] as const;
export type SortKey = (typeof SORT_KEYS)[number];
const asSortKey = (raw: unknown): SortKey =>
  typeof raw === 'string' && (SORT_KEYS as readonly string[]).includes(raw) ? (raw as SortKey) : 'added';

/** How this screen sorts the people list (`sort` in the URL): added (list order) until changed. Only the screen's order. */
export const usePeopleSort = () => useSearchParam('sort', asSortKey);

/** The form of a name compared: without surrounding spaces, ignoring case. */
const nameKey = (name: string) => name.trim().toLowerCase();

/**
 * The people in the order the screen shows them: by the sort key, equal keys keeping list order.
 * `dues`: due-total by person id ("n/a" where the grade has no rate; n/a sorts last).
 */
export function sortPeople(people: Person[], key: SortKey, dues: Record<string, string> | undefined): Person[] {
  if (key === 'added') return people;
  const cmp = (a: string, b: string) => (a < b ? -1 : a > b ? 1 : 0);
  const due = (p: Person) => {
    const n = Number(dues?.[p.id]);
    return dues?.[p.id] === undefined || dues[p.id] === '' || Number.isNaN(n) ? Infinity : n;
  };
  const by: (a: Person, b: Person) => number =
    key === 'name'
      ? (a, b) => cmp(nameKey(a.name), nameKey(b.name))
      : key === 'grade'
        ? (a, b) => cmp(a.grade, b.grade)
        : (a, b) => {
            const x = due(a);
            const y = due(b);
            return x === y ? 0 : x < y ? -1 : 1;
          };
  // Array.prototype.sort is stable: equal keys keep list order.
  return [...people].sort(by);
}
