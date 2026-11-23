import { useCallback, useEffect, useRef, useState } from 'react';

// Several cells of a person's row (hold, statement, retire) each show their own refusal as
// `person-error`. An error is removed as soon as the next action on that row is taken, by any of
// them: an action announces itself here and every other cell of the same row clears its error.
const actions = new EventTarget();

type RowAction = { personId: number; source: object };

/**
 * A row cell's error, cleared when another cell of the same person's row takes an action.
 * `act()` clears this cell's own error and announces the action to the rest of the row.
 */
export function useRowError(personId: number) {
  const [error, setError] = useState('');
  const self = useRef({});
  useEffect(() => {
    const listener = (e: Event) => {
      const a = (e as CustomEvent<RowAction>).detail;
      if (a.personId === personId && a.source !== self.current) setError('');
    };
    actions.addEventListener('row-action', listener);
    return () => actions.removeEventListener('row-action', listener);
  }, [personId]);
  const act = useCallback(() => {
    setError('');
    actions.dispatchEvent(new CustomEvent<RowAction>('row-action', { detail: { personId, source: self.current } }));
  }, [personId]);
  return { error, setError, act };
}
