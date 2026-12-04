import { useSyncExternalStore } from 'react';

// The people ticked for a bulk grade (the `person-select` checkbox on each person's row), shared by
// every row and the bulk-grade panel. Kept in memory only: it is not part of the stored data.
let selected: ReadonlySet<number> = new Set();
const listeners = new Set<() => void>();

function set(next: ReadonlySet<number>) {
  selected = next;
  listeners.forEach((l) => l());
}

function subscribe(listener: () => void) {
  listeners.add(listener);
  return () => listeners.delete(listener);
}

/** The ids of the ticked people. */
export function useSelectedPeople(): ReadonlySet<number> {
  return useSyncExternalStore(subscribe, () => selected);
}

/** Tick or untick a person. */
export function selectPerson(id: number, on: boolean) {
  const next = new Set(selected);
  if (on) next.add(id);
  else next.delete(id);
  set(next);
}

/** Untick every person. */
export function clearSelectedPeople() {
  set(new Set());
}
