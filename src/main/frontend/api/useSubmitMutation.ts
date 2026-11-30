import { type DefaultError, type MutateOptions, useMutation, type UseMutationOptions } from '@tanstack/react-query';
import { useCallback, useRef } from 'react';

/**
 * useMutation for a form submit or an action button: while one submit is in flight, a further
 * `mutate` is ignored, so a double click (or a second Enter) before the first submit has answered
 * stores one record, not two. The guard is a ref, set synchronously, because a button's
 * `disabled={isPending}` only takes effect after the next render — too late for a double click.
 */
export function useSubmitMutation<TData = unknown, TError = DefaultError, TVariables = void, TContext = unknown>(
  options: UseMutationOptions<TData, TError, TVariables, TContext>,
) {
  const inFlight = useRef(false);
  const mutation = useMutation<TData, TError, TVariables, TContext>({
    ...options,
    onSettled: (...args) => {
      inFlight.current = false;
      return options.onSettled?.(...args);
    },
  });
  const { mutate: run, reset: clear } = mutation;
  const mutate = useCallback(
    (variables: TVariables, opts?: MutateOptions<TData, TError, TVariables, TContext>) => {
      if (inFlight.current) return;
      inFlight.current = true;
      run(variables, opts);
    },
    [run],
  );
  // A form clears its last result (its error) on every change and submit; while a submit is in
  // flight there is nothing to clear, and clearing would drop that submit's own callbacks.
  const reset = useCallback(() => {
    if (!inFlight.current) clear();
  }, [clear]);
  return { ...mutation, mutate, reset };
}
