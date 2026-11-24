import { asString, useSearchParam } from '../../url/useSearchParam';

/** The signed-in name ('' when nobody has signed in). It lives in the URL, as `user`. */
export function useCurrentUser(): [string, (name: string | undefined) => void] {
  return useSearchParam('user', asString);
}
