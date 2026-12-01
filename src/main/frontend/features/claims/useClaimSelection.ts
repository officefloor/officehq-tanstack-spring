import { useSyncExternalStore } from 'react';

/**
 * The claims selected (by their checkboxes) for a bulk action, kept per sheet in the page. Shared
 * by every claim row and the bulk bar; never stored on the server.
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

/** The sheet's selected claim ids. */
export function useClaimSelection(sheetId: string): ReadonlySet<number> {
  return useSyncExternalStore(subscribe, () => selected.get(sheetId) ?? EMPTY);
}

/** Select or unselect one claim. */
export function selectClaim(sheetId: string, claimId: number, on: boolean) {
  const next = new Set(selected.get(sheetId) ?? EMPTY);
  if (on) next.add(claimId);
  else next.delete(claimId);
  set(sheetId, next);
}

/** Unselect every claim on the sheet. */
export function clearClaimSelection(sheetId: string) {
  set(sheetId, EMPTY);
}
