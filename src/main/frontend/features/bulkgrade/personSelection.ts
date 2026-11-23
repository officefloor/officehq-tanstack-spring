import { useQuery, useQueryClient } from '@tanstack/react-query';

/** The query key for the people selected on the sheet; held only in the client's cache, so loading
 *  the sheet again (which resets everything under ['sheet', id]) clears the selection. */
const personSelectionKey = (sheetId: string) => ['sheet', sheetId, 'personSelection'] as const;

/** The ids of the selected people, and setters to change them. */
export function usePersonSelection(sheetId: string) {
  const queryClient = useQueryClient();
  const key = personSelectionKey(sheetId);
  const selection = useQuery({
    queryKey: key,
    queryFn: () => [] as number[],
    initialData: [] as number[],
    staleTime: Infinity,
    gcTime: Infinity,
  });
  const set = (id: number, on: boolean) =>
    queryClient.setQueryData<number[]>(key, (prev = []) =>
      on ? (prev.includes(id) ? prev : [...prev, id]) : prev.filter((x) => x !== id),
    );
  const clear = () => queryClient.setQueryData<number[]>(key, []);
  return { ids: selection.data, set, clear };
}
