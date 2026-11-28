import { useSyncExternalStore } from 'react';
import type { ReactNode } from 'react';

/**
 * The people list's columns this user's screen can switch off. A column switched off has no cell
 * on the screen at all; nothing it figures is touched (totals, the header, the summary …).
 * This is the screen's own choice (not the sheet's): all on when the screen is first opened, and
 * left as it is by loading a sheet.
 */
export const COLUMN_KEYS = [
  'claimed',
  'due-total',
  'excess',
  'statement-count',
  'stated-total',
  'statement-date',
  'overdue-count',
  'overdue-total',
  'score',
  'patrons',
  'backing',
  'hold',
  'retired',
  'terms',
  'contact',
  'aliases',
] as const;
export type ColumnKey = (typeof COLUMN_KEYS)[number];

let hidden: ReadonlySet<ColumnKey> = new Set();
const listeners = new Set<() => void>();
const subscribe = (l: () => void) => {
  listeners.add(l);
  return () => {
    listeners.delete(l);
  };
};

/** The columns switched off on this screen. */
export function useHiddenColumns(): ReadonlySet<ColumnKey> {
  return useSyncExternalStore(subscribe, () => hidden);
}

/** Whether this screen shows the column. */
export function useColumnShown(key: ColumnKey): boolean {
  return !useHiddenColumns().has(key);
}

export function setColumnShown(key: ColumnKey, on: boolean): void {
  const next = new Set(hidden);
  if (on) next.delete(key);
  else next.add(key);
  hidden = next;
  listeners.forEach((l) => l());
}

/** A cell of a switchable column: on the screen only while this screen shows the column. */
export function Col({ k, children }: { k: ColumnKey; children: ReactNode }) {
  return useColumnShown(k) ? children : null;
}
