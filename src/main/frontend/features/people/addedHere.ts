import { useEffect, useSyncExternalStore } from 'react';

// The people this screen itself added (by the person form or the quick-add bar) since the sheet was
// last loaded: a restricted user keeps seeing on the list a person they just added, until the sheet
// is loaded again (then only the crews rule decides). This screen's own state; loading any sheet
// (re-loading the same one included) starts with nobody.
let state: { sheet: string; ids: ReadonlySet<number> } = { sheet: '', ids: new Set() };
const listeners = new Set<() => void>();

function set(next: typeof state) {
  state = next;
  listeners.forEach((l) => l());
}

/** Note that this screen added the person on the sheet. */
export function markAddedHere(sheet: string, personId: number): void {
  const base = state.sheet === sheet ? state.ids : new Set<number>();
  set({ sheet, ids: new Set(base).add(personId) });
}

/** The people this screen added on the sheet since it was loaded. */
export function useAddedHere(sheet: string): ReadonlySet<number> {
  const current = useSyncExternalStore(
    (l) => {
      listeners.add(l);
      return () => listeners.delete(l);
    },
    () => state,
  );
  // another sheet on screen (a load): forget what was added on the one before
  useEffect(() => {
    if (state.sheet !== sheet) set({ sheet, ids: new Set() });
  }, [sheet]);
  return current.sheet === sheet ? current.ids : new Set<number>();
}
