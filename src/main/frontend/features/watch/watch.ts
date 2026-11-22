import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { sheetKey } from '../session/session';

/** Query key for the people the user watches; under sheetKey, so a re-load re-reads it. */
export const watchesKey = (sheet: string, user: string) => [...sheetKey(sheet), 'watches', user] as const;

const sheetPath = (sheet: string) => `/api/sheets/${encodeURIComponent(sheet)}`;
export const watchPath = (sheet: string, personId: number) => `${sheetPath(sheet)}/people/${personId}/watch`;

/** The ids of the people the signed-in user watches on the sheet. */
export function useWatches(sheet: string, user: string) {
  return useQuery({
    queryKey: watchesKey(sheet, user),
    queryFn: () =>
      getJson<number[]>(`${sheetPath(sheet)}/watches?user=${encodeURIComponent(user)}`),
  });
}
