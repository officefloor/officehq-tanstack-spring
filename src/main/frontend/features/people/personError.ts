import { useCallback, useId, useSyncExternalStore } from 'react';

/**
 * The one error a person's row shows (`person-error`). The row's actions (statement, hold, retire)
 * share it: each action taken on the row replaces whatever error the row showed before, so a
 * refusal of one action never lingers beside the next.
 */
type RowError = { owner: string; message: string };

const errors = new Map<string, RowError>();
const listeners = new Set<() => void>();

function subscribe(listener: () => void) {
  listeners.add(listener);
  return () => {
    listeners.delete(listener);
  };
}

/** The row's error as this cell shows it ('' unless this cell set it), and its setter. */
export function usePersonError(sheet: string, personId: number): [string, (message: string) => void] {
  const owner = useId();
  const key = `${sheet}\u0000${personId}`;
  const current = useSyncExternalStore(subscribe, () => errors.get(key));
  const set = useCallback(
    (message: string) => {
      const was = errors.get(key);
      if (message === '' && (was === undefined || was.message === '')) return;
      errors.set(key, { owner, message });
      listeners.forEach((l) => l());
    },
    [key, owner],
  );
  return [current && current.owner === owner ? current.message : '', set];
}

/**
 * Clears the row errors of these people: an action taken on their rows from outside the row (a
 * bulk action over the selected people) replaces whatever error the rows showed before.
 */
export function clearPersonErrors(sheet: string, personIds: Iterable<number>) {
  let changed = false;
  for (const id of personIds) {
    const key = `${sheet}\u0000${id}`;
    const was = errors.get(key);
    if (was !== undefined && was.message !== '') {
      errors.set(key, { owner: was.owner, message: '' });
      changed = true;
    }
  }
  if (changed) listeners.forEach((l) => l());
}
