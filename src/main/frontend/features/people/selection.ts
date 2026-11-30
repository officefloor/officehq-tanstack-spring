import { useSyncExternalStore } from 'react';

// The people ticked for a bulk action, per sheet. Kept in the page (not the store or the URL): a
// selection is the signed-in user's own, and it is dropped once a bulk action has run.
const selected = new Map<string, ReadonlySet<number>>();
const listeners = new Set<() => void>();
const NONE: ReadonlySet<number> = new Set();

function emit() {
  listeners.forEach((l) => l());
}

function subscribe(l: () => void) {
  listeners.add(l);
  return () => listeners.delete(l);
}

/** The ids of the sheet's selected people. */
export function useSelectedPeople(sheet: string): ReadonlySet<number> {
  return useSyncExternalStore(subscribe, () => selected.get(sheet) ?? NONE);
}

/** Tick or untick a person. */
export function selectPerson(sheet: string, id: number, on: boolean): void {
  const next = new Set(selected.get(sheet) ?? NONE);
  if (on) next.add(id);
  else next.delete(id);
  selected.set(sheet, next);
  emit();
}

/** Untick every person of the sheet. */
export function clearSelectedPeople(sheet: string): void {
  selected.delete(sheet);
  emit();
}
