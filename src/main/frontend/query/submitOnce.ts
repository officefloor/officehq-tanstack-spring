import { useRef } from 'react';

type Submittable<TVars> = {
  mutateAsync: (vars: TVars) => Promise<unknown>;
  reset: () => void;
};

/**
 * Submit a form's mutation at most once at a time. A second submit (a double click, Enter pressed
 * twice) made before the first has answered is dropped, so it stores one record, not two. The guard
 * is a ref, set synchronously, because a button's `disabled={isPending}` only takes effect once
 * React has re-rendered — too late for a second click already queued. Submitting clears the form's
 * old error first.
 */
export function useSubmitOnce<TVars>(mutation: Submittable<TVars>): (vars: TVars) => void {
  const inFlight = useRef(false);
  return (vars: TVars) => {
    if (inFlight.current) return;
    inFlight.current = true;
    mutation.reset();
    mutation
      .mutateAsync(vars)
      .catch(() => {
        /* the mutation's state carries the error, which the form shows */
      })
      .finally(() => {
        inFlight.current = false;
      });
  };
}
