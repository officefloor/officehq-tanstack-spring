import { useCallback, useRef } from 'react';

/**
 * Guards a form (or action) so that submitting it again before the first submit has answered does
 * nothing: a double click stores one record, not two. The guard is set synchronously, before React
 * re-renders the button as disabled. `run` is the submit's promise, e.g. `() => save.mutateAsync(x)`;
 * its failure is shown through the mutation's own state, so it is not rethrown here.
 */
export function useSubmitOnce() {
  const busy = useRef(false);
  return useCallback((run: () => Promise<unknown>) => {
    if (busy.current) return;
    busy.current = true;
    run()
      .catch(() => undefined)
      .finally(() => {
        busy.current = false;
      });
  }, []);
}
