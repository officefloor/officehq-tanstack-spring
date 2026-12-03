import { useSearchParam } from '../../url/useSearchParam';
import { useDueTotals } from '../rates/rates.slot';
import type { Person } from './usePeople';

export const SORT_KEYS = ['added', 'name', 'grade', 'due-total'] as const;
export type SortKey = (typeof SORT_KEYS)[number];

const asSortKey = (raw: unknown): SortKey =>
  typeof raw === 'string' && (SORT_KEYS as readonly string[]).includes(raw) ? (raw as SortKey) : 'added';

/**
 * How the people list is ordered on this screen: a screen setting kept in the URL (so each user's
 * screen has its own), 'added' (list order) when the screen is first opened. It changes only what
 * the screen shows — the positions, and everything that works in list order, are unaffected.
 */
export function usePeopleSort() {
  return useSearchParam('sort', asSortKey);
}

/** A name as compared: without surrounding spaces, without regard to case. */
const nameKey = (name: string) => name.trim().toLowerCase();
const cmp = <T,>(a: T, b: T) => (a < b ? -1 : a > b ? 1 : 0);

/**
 * The people (given in list order) in the screen's sort order: by name as names are compared, by
 * grade, or by due-total (n/a last); equal keys keep list order.
 */
export function useSortedPeople(sheetId: string, listed: Person[]): Person[] {
  const [sort] = usePeopleSort();
  const dueOf = useDueTotals(sheetId);
  if (sort === 'added') return listed;
  const keyed = listed.map((p, i) => ({ p, i, due: sort === 'due-total' ? dueOf(p.id) : null }));
  keyed.sort((a, b) => {
    let c = 0;
    if (sort === 'name') c = cmp(nameKey(a.p.name), nameKey(b.p.name));
    else if (sort === 'grade') c = cmp(a.p.grade, b.p.grade);
    else if (a.due === null || b.due === null) c = a.due === b.due ? 0 : a.due === null ? 1 : -1;
    else c = cmp(a.due, b.due);
    return c || a.i - b.i;
  });
  return keyed.map((k) => k.p);
}
