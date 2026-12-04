import { asFlag, useSearchParam } from '../../url/useSearchParam';

/** Whether retired people are listed (URL search param `showRetired`): off when the screen is
 *  first opened, and left as it is by loading a sheet. */
export function useShowRetired(): [boolean, (on: boolean | undefined) => void] {
  return useSearchParam('showRetired', asFlag);
}
