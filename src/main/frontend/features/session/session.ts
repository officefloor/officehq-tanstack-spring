import { asString, useSearchParam } from '../../url/useSearchParam';

// Who is signed in and which sheet is active live in the URL (`user`, `sheet`), so any feature
// reads them directly and a reload keeps them.
export const useCurrentUser = () => useSearchParam('user', asString);
export const useCurrentSheet = () => useSearchParam('sheet', asString);
