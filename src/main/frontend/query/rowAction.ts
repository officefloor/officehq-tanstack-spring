import { useEffect, useRef } from 'react';
import { useSubmitOnce } from './submitOnce';

type Submittable<TVars> = {
  mutateAsync: (vars: TVars) => Promise<unknown>;
  reset: () => void;
};

// The actions on one row (a person's statement, hold, retire, …) are separate features, each with
// its own mutation, yet they share the row's one error element. Taking any action on a row clears
// every other action's old error on that row, so only the newest action's outcome shows.

const rows = new Map<string, Set<() => void>>();

/** Submit a row action at most once at a time, first clearing the old errors of the row's other actions. */
export function useRowAction<TVars>(row: string, mutation: Submittable<TVars>): (vars: TVars) => void {
  const submit = useSubmitOnce(mutation);
  const reset = useRef(mutation.reset);
  reset.current = mutation.reset;
  const mine = useRef(() => reset.current());

  useEffect(() => {
    const self = mine.current;
    let peers = rows.get(row);
    if (!peers) rows.set(row, (peers = new Set()));
    peers.add(self);
    return () => {
      peers.delete(self);
      if (peers.size === 0) rows.delete(row);
    };
  }, [row]);

  return (vars: TVars) => {
    rows.get(row)?.forEach((other) => {
      if (other !== mine.current) other();
    });
    submit(vars);
  };
}
