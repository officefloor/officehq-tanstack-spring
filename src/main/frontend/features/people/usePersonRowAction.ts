import { useCallback, useEffect, useRef } from 'react';

// The actions on a person's row live in separate cells (statement, hold, retire, ...), each with its
// own error. Taking the next action on the row removes the error an earlier one left: each cell
// registers its reset here, and calls the returned `announce` as it starts an action, which resets
// every other cell of the same person.
const rows = new Map<number, Set<{ current: () => void }>>();

export function usePersonRowAction(personId: number, reset: () => void): () => void {
  const self = useRef(reset);
  self.current = reset;
  useEffect(() => {
    let set = rows.get(personId);
    if (!set) rows.set(personId, (set = new Set()));
    set.add(self);
    return () => {
      set.delete(self);
      if (set.size === 0) rows.delete(personId);
    };
  }, [personId]);
  return useCallback(() => {
    rows.get(personId)?.forEach((r) => {
      if (r !== self) r.current();
    });
  }, [personId]);
}
