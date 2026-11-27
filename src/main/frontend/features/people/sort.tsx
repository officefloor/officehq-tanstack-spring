import { usePools } from '../pools/usePools';
import { useClaims } from '../claims/useClaims';
import { useSheetToday } from '../sheet/useSheet';
import { useSettings } from '../access/useAccess';
import { personDueTotal, useLate, useRates } from '../rates/useRates';
import { asString, useSearchParam } from '../../url/useSearchParam';
import type { PersonView } from './usePeople';

// How the people list is sorted on this screen. It belongs to the screen (the URL), not the store:
// it changes only the order rows are shown in, never their positions (list order), and loading a
// sheet leaves it as it is.
export const SORT_KEYS = ['added', 'name', 'grade', 'due-total'] as const;
export type SortKey = (typeof SORT_KEYS)[number];

const asSortKey = (raw: unknown): SortKey => {
  const s = asString(raw);
  return (SORT_KEYS as readonly string[]).includes(s) ? (s as SortKey) : 'added';
};

export function useSortKey() {
  return useSearchParam('sort', asSortKey);
}

export function SortSelect() {
  const [sort, setSort] = useSortKey();
  return (
    <label>
      Sort by{' '}
      <select
        data-testid="sort-by"
        value={sort}
        onChange={(e) => setSort(e.target.value === 'added' ? undefined : (e.target.value as SortKey))}
      >
        {SORT_KEYS.map((k) => (
          <option key={k} value={k}>
            {k}
          </option>
        ))}
      </select>
    </label>
  );
}

const nameKey = (name: string) => name.trim().toLowerCase();

/**
 * The people as the screen shows them, sorted by the screen's sort key. `added` is list order; `name`
 * compares as names are compared (ignoring case and surrounding spaces); `grade` by the grade in force;
 * `due-total` by the row's due-total, lowest first, n/a last. Equal keys keep list order (a stable sort).
 */
export function useSortedPeople(sheetId: string, people: PersonView[]): PersonView[] {
  const [sort] = useSortKey();
  const claims = useClaims(sheetId);
  const rates = useRates(sheetId);
  const today = useSheetToday(sheetId);
  const settings = useSettings(sheetId).data;
  const late = useLate(sheetId);
  const pools = usePools(sheetId);
  if (sort === 'added') return people;
  const list = [...people];
  if (sort === 'name') {
    list.sort((a, b) => {
      const x = nameKey(a.name);
      const y = nameKey(b.name);
      return x < y ? -1 : x > y ? 1 : 0;
    });
  } else if (sort === 'grade') {
    list.sort((a, b) => (a.grade < b.grade ? -1 : a.grade > b.grade ? 1 : 0));
  } else {
    const due = new Map<number, number>();
    for (const p of people) {
      const mine = (claims.data ?? []).filter((c) => c.personId === p.id);
      const shown = personDueTotal(p, mine, rates.data, today, settings?.floor, late, settings?.cap,
        { claims: claims.data ?? [], people, pools: pools.data });
      const n = Number(shown);
      due.set(p.id, shown === 'n/a' || shown === '' || Number.isNaN(n) ? Number.POSITIVE_INFINITY : n);
    }
    list.sort((a, b) => {
      const x = due.get(a.id)!;
      const y = due.get(b.id)!;
      return x === y ? 0 : x < y ? -1 : 1;
    });
  }
  return list;
}
