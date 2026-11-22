import { asString, useSearchParam } from '../../url/useSearchParam';

// The signed-in name and the active sheet id live in the URL (`user`, `sheet`), so a browser
// refresh keeps them and every feature reads them directly.
export const useCurrentUser = () => useSearchParam('user', asString);
export const useCurrentSheet = () => useSearchParam('sheet', asString);

/** Query-key root for everything kept under one sheet; invalidated when the sheet is (re)loaded. */
export const sheetKey = (sheet: string) => ['sheet', sheet] as const;
