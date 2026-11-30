import { useEffect, useRef } from 'react';

/** Each slot on a person's row shows its own error. An action taken on the row clears every slot's
 *  error on that row, so an error left over from an earlier action never lingers next to a new one. */
const rowActions = new EventTarget();

/** Subscribe `clear` to actions on the person's row; returns the function that announces an action
 *  (clearing every slot's error on the row, this one's included). Call it before acting. */
export function useRowAction(personId: number, clear: () => void): () => void {
  const latest = useRef(clear);
  latest.current = clear;
  useEffect(() => {
    const type = `row-${personId}`;
    const listener = () => latest.current();
    rowActions.addEventListener(type, listener);
    return () => rowActions.removeEventListener(type, listener);
  }, [personId]);
  return () => {
    rowActions.dispatchEvent(new Event(`row-${personId}`));
  };
}
