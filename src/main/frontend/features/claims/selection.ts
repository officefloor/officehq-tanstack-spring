import { useSyncExternalStore } from 'react';
import { useCurrentSheet } from '../session/session';

// The claims selected (by their checkboxes) for a bulk action: this screen's own choice, kept for
// the sheet it was made on — loading another sheet starts with nothing selected.
let state: { sheet: string; ids: ReadonlySet<number> } = { sheet: '', ids: new Set() };
const listeners = new Set<() => void>();

function set(next: typeof state) {
  state = next;
  listeners.forEach((l) => l());
}

export function useSelectedClaims(): {
  ids: ReadonlySet<number>;
  toggle: (id: number, on: boolean) => void;
  clear: () => void;
} {
  const [sheet] = useCurrentSheet();
  const current = useSyncExternalStore(
    (l) => {
      listeners.add(l);
      return () => listeners.delete(l);
    },
    () => state,
  );
  const ids = current.sheet === sheet ? current.ids : new Set<number>();
  return {
    ids,
    toggle: (id, on) => {
      const base = state.sheet === sheet ? state.ids : new Set<number>();
      const next = new Set(base);
      if (on) next.add(id);
      else next.delete(id);
      set({ sheet, ids: next });
    },
    clear: () => set({ sheet, ids: new Set() }),
  };
}
