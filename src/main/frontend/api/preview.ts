import { useSyncExternalStore } from 'react';

// The preview date this screen is set to (YYYY-MM-DD), or '' for none. Like the as-of date it belongs to this screen
// only — the signed-in user's — so it is held here, not on the server: every read the screen makes carries it
// (api/http.ts), and the server answers it from the sheet's current records as though the sheet's today were that date.
// Changes never carry it: they use the sheet's real today.
let current = '';
// The preview date shown: it follows `current` once the sheet has been re-read with it.
let shown = '';
const listeners = new Set<() => void>();

export const PREVIEW_HEADER = 'X-Preview-Date';

export function getPreview(): string {
  return current;
}

export function setPreview(date: string): void {
  if (date === current) return;
  current = date;
  listeners.forEach((l) => l());
}

export function setShownPreview(date: string): void {
  if (date === shown) return;
  shown = date;
  listeners.forEach((l) => l());
}

const getShown = () => shown;

function subscribe(l: () => void): () => void {
  listeners.add(l);
  return () => listeners.delete(l);
}

/** The preview date the screen shows the sheet with, '' for none: set once the sheet has been re-read with it. */
export function useShownPreview(): string {
  return useSyncExternalStore(subscribe, getShown, getShown);
}
