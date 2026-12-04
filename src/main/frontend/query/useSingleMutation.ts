import { useCallback, useRef } from 'react';
import { useMutation } from '@tanstack/react-query';
import type { DefaultError, UseMutationOptions } from '@tanstack/react-query';

// useMutation that ignores a second mutate() while the first has not answered yet (including its
// onSuccess/onError, e.g. the re-read of the data it changed). A disabled submit button alone is
// not enough: a double click sends its second click before React has re-rendered the button, so
// a form submitted twice would store two records. The guard is a ref, set synchronously.
export function useSingleMutation<TData = unknown, TVariables = void, TContext = unknown>(
  options: UseMutationOptions<TData, DefaultError, TVariables, TContext>,
) {
  const inFlight = useRef(false);
  const mutation = useMutation<TData, DefaultError, TVariables, TContext>({
    ...options,
    onSettled: (...args) => {
      inFlight.current = false;
      return options.onSettled?.(...args);
    },
  });
  const { mutate: run } = mutation;
  const mutate = useCallback(
    (variables: TVariables) => {
      if (inFlight.current) return;
      inFlight.current = true;
      run(variables);
    },
    [run],
  );
  return { ...mutation, mutate };
}
