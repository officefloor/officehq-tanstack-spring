import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

export type Sheet = { id: string };

export const sheetKey = (id: string) => ['sheet', id] as const;

/** The active sheet as the store holds it; disabled until a sheet id and a user are set. */
export function useSheet(id: string, user: string) {
  return useQuery({
    queryKey: sheetKey(id),
    queryFn: () => getJson<Sheet>(`/api/sheets/${encodeURIComponent(id)}`, user),
    enabled: id !== '' && user !== '',
  });
}
