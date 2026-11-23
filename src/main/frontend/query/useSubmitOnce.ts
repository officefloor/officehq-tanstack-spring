import { useCallback, useRef } from 'react';

/**
 * Guards a form's submit so a second submit before the first has answered is dropped: a double
 * click lands both clicks before React re-renders the disabled button, so `isPending` alone cannot
 * stop it. Pass the mutation's `mutateAsync` call; its own onSuccess/onError still handle the
 * outcome, the guard only swallows the rejected promise.
 */
export function useSubmitOnce() {
  const busy = useRef(false);
  return useCallback((start: () => Promise<unknown>) => {
    if (busy.current) return;
    busy.current = true;
    start()
      .catch(() => {
        /* reported by the mutation's onError */
      })
      .finally(() => {
        busy.current = false;
      });
  }, []);
}
