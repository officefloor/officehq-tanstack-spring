import { useQuery } from '@tanstack/react-query';
import { getJson, postJson } from '../../api/http';
import { sheetKey } from '../sheet/sheetQuery';

/** A person and one of the patrons they have named (both people on the sheet). */
export type PatronLink = { personId: number; patronId: number };

// Kept under the sheet's key, so (re-)loading a sheet drops it and re-reads it from the store.
export const patronsKey = (sheetId: string) => [...sheetKey(sheetId), 'patrons'] as const;

const base = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}`;

/** Every person-patron link on the sheet. */
export function usePatrons(sheetId: string, user: string) {
  return useQuery({
    queryKey: patronsKey(sheetId),
    queryFn: () => getJson<PatronLink[]>(`${base(sheetId)}/patrons`, user),
    enabled: sheetId !== '' && user !== '',
  });
}

/** Name another person as the person's patron; refused (409) for themselves or a repeat. */
export function addPatron(sheetId: string, personId: number, patronId: number, user: string) {
  return postJson<PatronLink>(`${base(sheetId)}/people/${personId}/patrons`, { patronId }, user);
}
