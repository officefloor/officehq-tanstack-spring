import { useSyncExternalStore } from 'react';
import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { useCurrentSheet } from '../session/session';

/**
 * A person; `version` is raised on every save (an edit sends the version its editor loaded). A
 * person with a retirement date (`retiredFrom`) is retired, whatever the date. A person on hold
 * (`held`) has their OPEN claims counted in no live total. `patronIds` are the other people on the
 * sheet the person has named as patrons.
 */
export type Person = {
  id: number;
  name: string;
  grade: string;
  version: number;
  retired: boolean;
  retiredFrom: string | null;
  held: boolean;
  patronIds: number[];
};

export const GRADES = ['A', 'B', 'C'] as const;

export const peopleKey = (sheet: string) => ['sheet', sheet, 'people'] as const;

/** The active sheet's people, in the order they were added. Kept under ['sheet', id]. */
export function usePeople() {
  const [sheet] = useCurrentSheet();
  return useQuery({
    queryKey: peopleKey(sheet),
    queryFn: () => getJson<Person[]>(`/api/sheets/${encodeURIComponent(sheet)}/people`),
    enabled: sheet !== '',
  });
}

// "Show retired": this screen's own choice (not the sheet's). Off when the screen is first opened,
// and left as it is by loading a sheet.
let showRetired = false;
const listeners = new Set<() => void>();

export function useShowRetired(): [boolean, (on: boolean) => void] {
  const on = useSyncExternalStore(
    (l) => {
      listeners.add(l);
      return () => listeners.delete(l);
    },
    () => showRetired,
  );
  const set = (next: boolean) => {
    showRetired = next;
    listeners.forEach((l) => l());
  };
  return [on, set];
}
