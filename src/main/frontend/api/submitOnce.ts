import { useCallback, useRef } from 'react';

/**
 * A latch for a form's submit: a form submitted again before its first submit has answered (a
 * double click) sends it once. The disabled button alone is not enough, as the second click can
 * land before the re-render that disables it.
 *
 * `take()` is true when the submit may go ahead (and holds the latch); `release()` frees it once
 * the request has answered — call it from the mutation's `onSettled`.
 */
export function useSubmitOnce() {
  const busy = useRef(false);
  const take = useCallback(() => {
    if (busy.current) return false;
    busy.current = true;
    return true;
  }, []);
  const release = useCallback(() => {
    busy.current = false;
  }, []);
  return { take, release };
}
