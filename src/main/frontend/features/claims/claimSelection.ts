import { useSyncExternalStore } from 'react';

// The claims ticked for a bulk action (the `claim-select` checkbox on each claim), shared by every
// claim row and the bulk buttons. Kept in memory only: it is not part of the stored data.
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

/** The ids of the ticked claims. */
export function useSelectedClaims(): ReadonlySet<number> {
  return useSyncExternalStore(subscribe, () => selected);
}

/** Tick or untick a claim. */
export function selectClaim(id: number, on: boolean) {
  const next = new Set(selected);
  if (on) next.add(id);
  else next.delete(id);
  set(next);
}

/** Untick every claim. */
export function clearSelectedClaims() {
  set(new Set());
}
