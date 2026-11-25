import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** One of a person's patrons: another person on the sheet they have named. */
export type Patron = { id: number; personId: number; patronId: number };

export const patronsKey = (sheetId: string) => ['sheet', sheetId, 'patrons'] as const;

/** Every person's patrons on the sheet, in the order they were named. */
export function usePatrons(sheetId: string) {
  return useQuery({
    queryKey: patronsKey(sheetId),
    queryFn: () => getJson<Patron[]>(`/api/sheets/${encodeURIComponent(sheetId)}/patrons`),
  });
}
