import { asString, useSearchParam } from '../../url/useSearchParam';

/** The signed-in name and the active sheet id. Both live in the URL (`user`, `sheet`). */
export function useCurrentUser() {
  return useSearchParam('user', asString);
}

export function useCurrentSheet() {
  return useSearchParam('sheet', asString);
}
