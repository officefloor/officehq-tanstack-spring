import { useSyncExternalStore } from 'react';

/**
 * The people ticked on each sheet, for the actions that work on several people at once. Kept for
 * the page's life, shared by every person row and the bulk panels.
 */
const selected = new Map<string, Set<number>>();
const listeners = new Set<() => void>();
const empty: Set<number> = new Set();

function emit() {
  for (const l of listeners) l();
}

function subscribe(listener: () => void) {
  listeners.add(listener);
  return () => listeners.delete(listener);
}

/** Ticks or unticks a person. */
export function setPersonSelected(sheetId: string, personId: number, on: boolean) {
  const next = new Set(selected.get(sheetId) ?? empty);
  if (on) next.add(personId);
  else next.delete(personId);
  selected.set(sheetId, next);
  emit();
}

/** Unticks every person on the sheet. */
export function clearPersonSelection(sheetId: string) {
  selected.set(sheetId, new Set());
  emit();
}

/** The ids of the people ticked on the sheet. */
export function usePersonSelection(sheetId: string): Set<number> {
  return useSyncExternalStore(subscribe, () => selected.get(sheetId) ?? empty);
}
