import { useMutation } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { queryClient } from '../../query/queryClient';
import { asString, useSearchParam } from '../../url/useSearchParam';

export type Sheet = { id: string };

/** The active sheet id, kept in the URL (`?sheet=`); '' when none is loaded. */
export function useActiveSheet(): [string, (id: string | undefined) => void] {
  return useSearchParam('sheet', asString);
}

/**
 * Load a sheet by id: the server makes it (empty) when it has never been loaded. Every query of
 * the sheet lives under ['sheet', id, ...], so loading it — again or for the first time — makes
 * the screen re-read it from the store.
 */
export function useLoadSheet() {
  const [, setActive] = useActiveSheet();
  return useMutation({
    mutationFn: (id: string) => postJson<Sheet>('/api/sheets/load', { id }),
    onSuccess: async (sheet) => {
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheet.id] });
      setActive(sheet.id);
    },
  });
}
