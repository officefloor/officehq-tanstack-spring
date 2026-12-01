import { useEffect, useRef } from 'react';

/** Each person row's error resets, keyed by sheet and person. */
const rows = new Map<string, Set<() => void>>();

/**
 * Joins a person-row control to the row's other actions: the returned function, called when the
 * control's action is taken, clears every row control's old error first (the row shows one error
 * at a time, so an action never leaves another action's error showing).
 */
export function usePersonRowAction(sheetId: string, personId: number, reset: () => void): () => void {
  const key = `${sheetId}\u0000${personId}`;
  const latest = useRef(reset);
  latest.current = reset;
  useEffect(() => {
    const own = () => latest.current();
    let set = rows.get(key);
    if (!set) rows.set(key, (set = new Set()));
    set.add(own);
    return () => {
      set.delete(own);
      if (set.size === 0) rows.delete(key);
    };
  }, [key]);
  return () => rows.get(key)?.forEach((r) => r());
}
