import { useSyncExternalStore } from 'react';

// The as-of date this screen is set to (YYYY-MM-DD), or '' for none. It belongs to this screen only — the signed-in
// user's — so it is held here, not on the server: every request the screen makes carries it (api/http.ts), and the
// server answers a read with the sheet as it stood then and refuses every change.
let current = '';
// The as-of date shown: it follows `current` once the sheet has been re-read as of it.
let shown = '';
const listeners = new Set<() => void>();

export const AS_OF_HEADER = 'X-As-Of';

export function getAsOf(): string {
  return current;
}

export function setAsOf(date: string): void {
  if (date === current) return;
  current = date;
  listeners.forEach((l) => l());
}

export function setShownAsOf(date: string): void {
  if (date === shown) return;
  shown = date;
  listeners.forEach((l) => l());
}

const getShown = () => shown;

function subscribe(l: () => void): () => void {
  listeners.add(l);
  return () => listeners.delete(l);
}

/** The as-of date this screen is set to, '' for none. */
export function useAsOf(): string {
  return useSyncExternalStore(subscribe, getAsOf, getAsOf);
}

/** The as-of date the screen shows the sheet as of, '' for none: set once the sheet has been re-read as of it. */
export function useShownAsOf(): string {
  return useSyncExternalStore(subscribe, getShown, getShown);
}
