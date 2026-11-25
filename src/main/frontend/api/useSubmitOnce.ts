import { useRef } from 'react';
import { useMutation } from '@tanstack/react-query';
import type { UseMutationOptions } from '@tanstack/react-query';

/**
 * A form's save, submitted at most once at a time: a second submit while the first has not yet
 * answered (a double click on submit) is ignored, so it stores one record, not two. The guard is
 * a ref, set the moment the form is submitted — the button's `disabled={isPending}` only takes
 * effect on the next render, too late for a second click in the same instant. It is released once
 * the save has settled, after its `onSuccess`/`onError` have run.
 *
 * Returns the mutation (for its state) and `submit`, which clears the last outcome and saves.
 */
export function useSubmitOnce<TData, TVariables>(options: UseMutationOptions<TData, Error, TVariables>) {
  const busy = useRef(false);
  const mutation = useMutation<TData, Error, TVariables>({
    ...options,
    onSettled: (...args) => {
      busy.current = false;
      return options.onSettled?.(...args);
    },
  });
  const submit = (variables: TVariables) => {
    if (busy.current) return;
    busy.current = true;
    mutation.reset();
    mutation.mutate(variables);
  };
  return [mutation, submit] as const;
}
