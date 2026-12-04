import { asString, useSearchParam } from '../../url/useSearchParam';

/** The signed-in name (URL search param `user`); '' when no one is signed in. */
export function useCurrentUser(): [string, (user: string | undefined) => void] {
  return useSearchParam('user', asString);
}

/** The active sheet id (URL search param `sheet`); '' when no sheet is loaded. */
export function useSheetId(): [string, (sheet: string | undefined) => void] {
  return useSearchParam('sheet', asString);
}
