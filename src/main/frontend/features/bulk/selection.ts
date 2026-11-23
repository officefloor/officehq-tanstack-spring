import { useQuery, useQueryClient } from '@tanstack/react-query';

/** The query key for the claims selected on the sheet; held only in the client's cache, so loading
 *  the sheet again (which resets everything under ['sheet', id]) clears the selection. */
export const selectionKey = (sheetId: string) => ['sheet', sheetId, 'selection'] as const;

/** The ids of the selected claims, and setters to change them. */
export function useClaimSelection(sheetId: string) {
  const queryClient = useQueryClient();
  const key = selectionKey(sheetId);
  const selection = useQuery({
    queryKey: key,
    queryFn: () => [] as number[],
    initialData: [] as number[],
    staleTime: Infinity,
    gcTime: Infinity,
  });
  const ids = selection.data;
  const set = (id: number, on: boolean) =>
    queryClient.setQueryData<number[]>(key, (prev = []) =>
      on ? (prev.includes(id) ? prev : [...prev, id]) : prev.filter((x) => x !== id),
    );
  const clear = () => queryClient.setQueryData<number[]>(key, []);
  return { ids, set, clear };
}
