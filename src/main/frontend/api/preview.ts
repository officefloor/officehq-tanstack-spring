import { useSyncExternalStore } from 'react';

// The preview date of this user's screen (YYYY-MM-DD), or '' when none is set. It belongs to this
// screen only — never stored on the server: every read about a sheet carries it (see http.ts), and the
// server answers it over the sheet's current records as if the sheet's today were that date. Changes
// never carry it: they use the sheet's real today.
let current = '';
/** The signed-in user who set the preview: it belongs to their screen only. */
let owner = '';
const listeners = new Set<() => void>();

export function getPreview(): string {
  return current;
}

export function getPreviewOwner(): string {
  return owner;
}

export function setPreview(date: string, user = ''): void {
  owner = date === '' ? '' : user;
  if (date === current) return;
  current = date;
  listeners.forEach((l) => l());
}

export function usePreview(): string {
  return useSyncExternalStore(
    (l) => {
      listeners.add(l);
      return () => listeners.delete(l);
    },
    getPreview,
    getPreview,
  );
}
