import { useSyncExternalStore } from 'react';

// The as-of date of this user's screen (YYYY-MM-DD), or '' when none is set. It belongs to this
// screen only — never stored on the server: every request about a sheet carries it (see http.ts),
// and the server answers it from the sheet as it stood at the end of that date, refusing every change.
let current = '';
const listeners = new Set<() => void>();

export function getAsOf(): string {
  return current;
}

export function setAsOf(date: string): void {
  if (date === current) return;
  current = date;
  listeners.forEach((l) => l());
}

export function useAsOf(): string {
  return useSyncExternalStore(
    (l) => {
      listeners.add(l);
      return () => listeners.delete(l);
    },
    getAsOf,
    getAsOf,
  );
}
