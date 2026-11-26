import { useSyncExternalStore } from 'react';

// The people ticked for a bulk grade, per sheet. The selection belongs to the screen, not the store:
// it is shared between every person row's checkbox and the bulk grade that acts on it.
const selections = new Map<string, ReadonlySet<number>>();
const listeners = new Set<() => void>();
const NONE: ReadonlySet<number> = new Set();

function subscribe(listener: () => void) {
  listeners.add(listener);
  return () => listeners.delete(listener);
}

function set(sheetId: string, next: ReadonlySet<number>) {
  selections.set(sheetId, next);
  listeners.forEach((l) => l());
}

export function usePersonSelection(sheetId: string) {
  const selected = useSyncExternalStore(subscribe, () => selections.get(sheetId) ?? NONE);
  return {
    selected,
    toggle: (id: number, on: boolean) => {
      const next = new Set(selections.get(sheetId) ?? NONE);
      if (on) next.add(id);
      else next.delete(id);
      set(sheetId, next);
    },
    clear: () => set(sheetId, NONE),
  };
}
