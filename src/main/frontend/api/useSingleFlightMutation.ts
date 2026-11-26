import { useCallback, useRef } from 'react';
import { useMutation, type DefaultError, type UseMutationOptions } from '@tanstack/react-query';

// A mutation that runs at most once at a time. A form submitted twice before its first submit has
// answered (a double click, Enter pressed twice) sends ONE request: the button is disabled while
// pending, but that only takes effect once React re-renders, so a second click can land before
// it. The in-flight flag is a ref, set synchronously, and cleared once the mutation has settled
// (after its onSuccess/onError have run). While in flight, `reset` is ignored too, so a second
// submit cannot clear the pending state of the first.
export function useSingleFlightMutation<TData = unknown, TError = DefaultError, TVariables = void, TContext = unknown>(
  options: UseMutationOptions<TData, TError, TVariables, TContext>,
) {
  const inFlight = useRef(false);
  const m = useMutation<TData, TError, TVariables, TContext>({
    ...options,
    onSettled: async (...args) => {
      try {
        await options.onSettled?.(...args);
      } finally {
        inFlight.current = false;
      }
    },
  });
  const { mutate: rawMutate, reset: rawReset } = m;
  const mutate = useCallback(
    (variables: TVariables) => {
      if (inFlight.current) return;
      inFlight.current = true;
      rawMutate(variables);
    },
    [rawMutate],
  );
  const reset = useCallback(() => {
    if (!inFlight.current) rawReset();
  }, [rawReset]);
  return { ...m, mutate, reset };
}
