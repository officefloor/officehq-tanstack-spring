import { createContext, useContext } from 'react';

/**
 * Whether the reads below ignore this screen's as-of date and read the sheet as it stands now (the
 * consolidated figures do). Such reads are cached apart from the as-of ones: their query keys end
 * in 'live', so invalidating a sheet's key still reaches them.
 */
export const LiveReads = createContext(false);

/** The read options and key suffix for the reads under {@link LiveReads}. */
export function useLiveReads(): { live: boolean; suffix: readonly string[] } {
  const live = useContext(LiveReads);
  return { live, suffix: live ? ['live'] : [] };
}
