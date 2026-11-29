import { createContext, useContext } from 'react';

// Reads made inside a `LiveReads` provider set to true ignore the screen's as-of date: they are the store's figures
// now. Their queries are kept apart from the as-of ones (the key gains a trailing 'live'), still under ['sheet', id],
// so loading the sheet re-reads them too.
export const LiveReads = createContext(false);

/** Whether reads here ignore the screen's as-of date. */
export function useLiveReads(): boolean {
  return useContext(LiveReads);
}

/** The query key for a read here: as given, or with a trailing 'live' when reads here are live. */
export function liveKey<K extends readonly unknown[]>(key: K, live: boolean): readonly unknown[] {
  return live ? [...key, 'live'] : key;
}
