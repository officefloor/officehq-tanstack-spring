import { useCallback, useEffect, useRef, useState } from 'react';

// A person's row shows at most one error (person-error) at a time: the cells of a row each keep
// their own, and any cell that sets or clears its error (an action taken, a field changed on that
// row) removes the error the row's other cells show.
type Listener = (personId: number, owner: symbol) => void;
const listeners = new Set<Listener>();

/** A cell's error for a person's row; setting it (to anything) clears the row's other errors. */
export function useRowError(personId: number): [string, (error: string) => void] {
  const [error, setErrorState] = useState('');
  const owner = useRef(Symbol('row-error'));

  useEffect(() => {
    const listener: Listener = (id, from) => {
      if (id === personId && from !== owner.current) setErrorState('');
    };
    listeners.add(listener);
    return () => {
      listeners.delete(listener);
    };
  }, [personId]);

  const setError = useCallback(
    (next: string) => {
      listeners.forEach((l) => l(personId, owner.current));
      setErrorState(next);
    },
    [personId],
  );
  return [error, setError];
}

/** Remove the error a person's row shows: an action that acts on the row from outside it (a bulk
 *  action on the selected people) is the next action on that row. */
export function clearRowError(personId: number): void {
  const outside = Symbol('row-error-outside');
  listeners.forEach((l) => l(personId, outside));
}
