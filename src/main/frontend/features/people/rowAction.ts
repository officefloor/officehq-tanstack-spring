import { useCallback, useEffect, useId, useRef } from 'react';

// A person's row has several actions (statement, hold, retire) that each show a refusal as the row's error. Taking
// the next action on the row clears every earlier action's error, so an old refusal never outlives it.
const EVENT = 'person-row-action';

type Detail = { sheet: string; personId: number; source: string };

/** Registers `reset` (clearing this action's error) and returns `taken()`, called as this action is taken, which
 *  resets every other action on the same person's row. */
export function usePersonRowAction(sheet: string, personId: number, reset: () => void) {
  const source = useId();
  const resetRef = useRef(reset);
  resetRef.current = reset;
  useEffect(() => {
    const onAction = (e: Event) => {
      const d = (e as CustomEvent<Detail>).detail;
      if (d.sheet === sheet && d.personId === personId && d.source !== source) resetRef.current();
    };
    window.addEventListener(EVENT, onAction);
    return () => window.removeEventListener(EVENT, onAction);
  }, [sheet, personId, source]);
  return useCallback(() => {
    window.dispatchEvent(new CustomEvent<Detail>(EVENT, { detail: { sheet, personId, source } }));
  }, [sheet, personId, source]);
}
