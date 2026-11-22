import { useSyncExternalStore } from 'react';

// The claims selected for a bulk action, shared by every person's claim list and the bulk tools.
let selected: ReadonlySet<number> = new Set();
const listeners = new Set<() => void>();

function emit(next: ReadonlySet<number>) {
  selected = next;
  listeners.forEach((l) => l());
}

function subscribe(l: () => void) {
  listeners.add(l);
  return () => listeners.delete(l);
}

export function useSelectedClaims(): ReadonlySet<number> {
  return useSyncExternalStore(subscribe, () => selected);
}

export function setClaimSelected(id: number, on: boolean) {
  if (selected.has(id) === on) return;
  const next = new Set(selected);
  if (on) next.add(id);
  else next.delete(id);
  emit(next);
}

export function clearSelectedClaims() {
  if (selected.size > 0) emit(new Set());
}
