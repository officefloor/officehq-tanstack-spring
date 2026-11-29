import { usePersonDues } from '../rates/due.slot';
import { asString, useSearchParam } from '../../url/useSearchParam';
import { compareNames, type Person } from './people';

/** How the people list is sorted on this screen (`?sort=<key>`); added (list order) when the screen is first opened.
 *  Sorting changes only what the list shows: the positions, and everything done in list order, are unaffected. */
export const SORT_PARAM = 'sort';
export const SORT_KEYS = ['added', 'name', 'grade', 'due-total'] as const;
export type SortKey = (typeof SORT_KEYS)[number];

export const asSortKey = (raw: unknown): SortKey => {
  const s = asString(raw);
  return (SORT_KEYS as readonly string[]).includes(s) ? (s as SortKey) : 'added';
};

/** The people in the order the screen's sort shows them: by name as names compare, by grade, or by due-total (lowest
 *  first, n/a last); people with equal keys keep their list order. */
export function useSortedPeople(sheet: string, people: Person[]): Person[] {
  const [key] = useSearchParam(SORT_PARAM, asSortKey);
  const dues = usePersonDues(sheet);
  if (key === 'added') return people;
  const compare = (a: Person, b: Person): number => {
    if (key === 'name') return compareNames(a.name, b.name);
    if (key === 'grade') return a.grade < b.grade ? -1 : a.grade > b.grade ? 1 : 0;
    const x = dues.get(a.id);
    const y = dues.get(b.id);
    if (x === undefined || y === undefined) return x === y ? 0 : x === undefined ? 1 : -1;
    return x < y ? -1 : x > y ? 1 : 0;
  };
  return [...people].sort(compare); // a stable sort: equal keys keep list order
}
