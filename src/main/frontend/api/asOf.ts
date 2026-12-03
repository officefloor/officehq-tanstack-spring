import { useSyncExternalStore } from 'react';

// The as-of date this screen shows the sheet as of ('' when none): yyyy-MM-dd. It belongs to this
// screen alone — it is never stored on the server — so every request this screen makes carries it
// (api/http.ts sends it as the X-As-Of header): a read is answered as the sheet stood then, and a
// change is refused while it is set.
let asOf = '';
const listeners = new Set<() => void>();

export function getAsOf(): string {
  return asOf;
}

export function setAsOfDate(date: string): void {
  if (date === asOf) return;
  asOf = date;
  listeners.forEach((l) => l());
}

function subscribe(listener: () => void): () => void {
  listeners.add(listener);
  return () => listeners.delete(listener);
}

/** The as-of date this screen shows ('' when none), re-rendering when it changes. */
export function useAsOf(): string {
  return useSyncExternalStore(subscribe, getAsOf);
}
