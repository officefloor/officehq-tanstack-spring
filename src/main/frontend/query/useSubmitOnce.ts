import { useRef } from 'react';
import type { MutateOptions, UseMutationResult } from '@tanstack/react-query';

/**
 * A form's submit for a mutation that runs at most once at a time: a second submit before the
 * first has answered (a double click, Enter pressed twice) is ignored, so it stores one record,
 * not two. A disabled button alone cannot promise this — both clicks can land before React
 * re-renders it disabled — so the guard is a ref, set synchronously on the first submit.
 *
 * Each submit clears the mutation's old error first, as every form here does.
 */
export function useSubmitOnce<TData, TError, TVariables, TContext>(
  mutation: UseMutationResult<TData, TError, TVariables, TContext>,
) {
  const inFlight = useRef(false);
  return (variables: TVariables, options?: MutateOptions<TData, TError, TVariables, TContext>) => {
    if (inFlight.current) return;
    inFlight.current = true;
    mutation.reset();
    mutation.mutate(variables, {
      ...options,
      onSettled: (...args) => {
        inFlight.current = false;
        return options?.onSettled?.(...args);
      },
    });
  };
}
