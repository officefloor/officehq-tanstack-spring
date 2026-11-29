import { useQuery } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { asString, useSearchParam } from '../../url/useSearchParam';

// Who is signed in and which sheet is open both live in the URL (`user`, `sheet`), so every
// feature reads them directly with these hooks.
export const useCurrentUser = () => useSearchParam('user', asString);
export const useSheetParam = () => useSearchParam('sheet', asString);

export type SheetView = { id: string };

/** The loaded sheet: loading an id never used before starts an empty sheet on the server. */
export function useSheet() {
  const [user] = useCurrentUser();
  const [sheet] = useSheetParam();
  return useQuery({
    queryKey: ['sheet', sheet],
    queryFn: () => postJson<SheetView>(`/api/sheets/${encodeURIComponent(sheet)}/load`, { user }),
    enabled: user !== '' && sheet !== '',
  });
}
