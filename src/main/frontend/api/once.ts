import { useCallback, useRef } from 'react';

/**
 * Guards a form against being submitted again while its submit is still unanswered (a double
 * click, Enter pressed twice): the second submit is dropped, so one submit stores one record.
 * `run` starts the request and returns its promise (a mutation's mutateAsync); the form takes
 * submits again once it has settled, whether it went through or was refused.
 */
export function useSubmitOnce(): (run: () => Promise<unknown>) => void {
  const busy = useRef(false);
  return useCallback((run: () => Promise<unknown>) => {
    if (busy.current) return;
    busy.current = true;
    let pending: Promise<unknown>;
    try {
      pending = run();
    } catch (e) {
      busy.current = false;
      throw e;
    }
    pending.catch(() => { /* the mutation shows its own error */ }).finally(() => {
      busy.current = false;
    });
  }, []);
}
