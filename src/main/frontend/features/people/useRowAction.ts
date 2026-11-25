import { useEffect, useRef } from 'react';

/** The error resets of each person row's actions, by person id. */
const resets = new Map<number | string, Set<() => void>>();

/**
 * Ties one action of a person's row to the row's other actions: taking it (the returned `taken`)
 * clears the errors every other action on that row shows, so only the latest action's error is
 * left showing (the row's error is one `person-error` at a time).
 */
export function useRowAction(personId: number | string, reset: () => void) {
  const own = useRef(reset);
  own.current = reset;
  useEffect(() => {
    const mine = () => own.current();
    let set = resets.get(personId);
    if (!set) resets.set(personId, (set = new Set()));
    set.add(mine);
    return () => {
      set.delete(mine);
      if (set.size === 0) resets.delete(personId);
    };
  }, [personId]);
  return () => {
    for (const r of resets.get(personId) ?? []) r();
  };
}
