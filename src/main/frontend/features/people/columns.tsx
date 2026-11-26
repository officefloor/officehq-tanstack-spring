import { useSyncExternalStore } from 'react';

/**
 * The columns of the people list a user can switch off, each with its checkbox `column-<key>`.
 * The choice belongs to the user's screen: it is kept in this browser, per signed-in user, and
 * changes only which cells the rows show (no totals, header or summary depend on it).
 */
export const COLUMNS = [
  'claimed',
  'due-total',
  'excess',
  'statement-count',
  'stated-total',
  'statement-date',
  'overdue-count',
  'overdue-total',
  'patrons',
  'backing',
  'hold',
  'retired',
  'terms',
  'contact',
  'aliases',
] as const;
export type Column = (typeof COLUMNS)[number];

const storageKey = (user: string) => `officehq.hiddenColumns.${user}`;
const listeners = new Set<() => void>();
const cache = new Map<string, string>();

function read(user: string): string {
  if (!cache.has(user)) {
    let v = '';
    try {
      v = localStorage.getItem(storageKey(user)) ?? '';
    } catch {
      /* no storage: the choice lasts for this screen only */
    }
    cache.set(user, v);
  }
  return cache.get(user)!;
}

function subscribe(fn: () => void) {
  listeners.add(fn);
  return () => listeners.delete(fn);
}

export function setColumnShown(user: string, column: Column, shown: boolean) {
  const hidden = new Set(read(user).split(',').filter(Boolean));
  if (shown) hidden.delete(column);
  else hidden.add(column);
  const v = [...hidden].sort().join(',');
  cache.set(user, v);
  try {
    localStorage.setItem(storageKey(user), v);
  } catch {
    /* ignore */
  }
  listeners.forEach((l) => l());
}

/** Whether this user's screen shows the column. */
export function useColumnShown(user: string, column: Column): boolean {
  const hidden = useSyncExternalStore(subscribe, () => read(user));
  return !hidden.split(',').includes(column);
}

const LABELS: Record<Column, string> = {
  claimed: 'Claimed',
  'due-total': 'Due total',
  excess: 'Excess',
  'statement-count': 'Statements',
  'stated-total': 'Stated total',
  'statement-date': 'Statement date',
  'overdue-count': 'Overdue',
  'overdue-total': 'Overdue total',
  patrons: 'Patrons',
  backing: 'Backing',
  hold: 'Hold',
  retired: 'Retired',
  terms: 'Terms',
  contact: 'Contact',
  aliases: 'Aliases',
};

function ColumnBox({ user, column }: { user: string; column: Column }) {
  const shown = useColumnShown(user, column);
  return (
    <label>
      <input
        type="checkbox"
        data-testid={`column-${column}`}
        checked={shown}
        onChange={(e) => setColumnShown(user, column, e.target.checked)}
      />{' '}
      {LABELS[column]}
    </label>
  );
}

/** A checkbox per column of the people list. */
export function ColumnChooser({ user }: { user: string }) {
  return (
    <fieldset>
      <legend>Columns</legend>
      {COLUMNS.map((c) => (
        <span key={c}>
          <ColumnBox user={user} column={c} />{' '}
        </span>
      ))}
    </fieldset>
  );
}
