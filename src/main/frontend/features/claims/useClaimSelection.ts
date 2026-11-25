import { useSyncExternalStore } from 'react';

/**
 * The claims ticked on each sheet, for the actions that work on several claims at once. Kept for
 * the page's life, shared by every claim row and the bulk panel.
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

/** Ticks or unticks a claim. */
export function setClaimSelected(sheetId: string, claimId: number, on: boolean) {
  const next = new Set(selected.get(sheetId) ?? empty);
  if (on) next.add(claimId);
  else next.delete(claimId);
  selected.set(sheetId, next);
  emit();
}

/** Unticks every claim on the sheet. */
export function clearClaimSelection(sheetId: string) {
  selected.set(sheetId, new Set());
  emit();
}

/** The ids of the claims ticked on the sheet. */
export function useClaimSelection(sheetId: string): Set<number> {
  return useSyncExternalStore(subscribe, () => selected.get(sheetId) ?? empty);
}
