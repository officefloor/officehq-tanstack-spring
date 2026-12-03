import { useSyncExternalStore } from 'react';

/**
 * The people selected (by their row checkboxes) for a bulk action, kept per sheet in the page.
 * Shared by every person row and the bulk bars; never stored on the server.
 */
const selected = new Map<string, ReadonlySet<number>>();
const listeners = new Set<() => void>();
const EMPTY: ReadonlySet<number> = new Set();

function subscribe(listener: () => void) {
  listeners.add(listener);
  return () => {
    listeners.delete(listener);
  };
}

function set(sheetId: string, next: ReadonlySet<number>) {
  selected.set(sheetId, next);
  listeners.forEach((l) => l());
}

/** The sheet's selected person ids. */
export function usePersonSelection(sheetId: string): ReadonlySet<number> {
  return useSyncExternalStore(subscribe, () => selected.get(sheetId) ?? EMPTY);
}

/** Select or unselect one person. */
export function selectPerson(sheetId: string, personId: number, on: boolean) {
  const next = new Set(selected.get(sheetId) ?? EMPTY);
  if (on) next.add(personId);
  else next.delete(personId);
  set(sheetId, next);
}

/** Unselect every person on the sheet. */
export function clearPersonSelection(sheetId: string) {
  set(sheetId, EMPTY);
}
