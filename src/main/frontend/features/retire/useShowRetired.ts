import { asFlag, useSearchParam } from '../../url/useSearchParam';

/**
 * Whether retired people are listed: a screen toggle kept in the URL, off when the screen is first
 * opened and left as it is when another sheet is loaded.
 */
export function useShowRetired() {
  return useSearchParam('retired', asFlag);
}
