import { useQuery } from '@tanstack/react-query';
import { getJson, postJson, putJson } from '../../api/http';
import { sheetKey } from '../sheet/sheetQuery';

export const GRADES = ['A', 'B', 'C'] as const;

/** A person on a sheet as the store holds it. */
export type Person = { id: number; name: string; grade: string };
export type PersonInput = { name: string; grade: string };

// Kept under the sheet's key, so (re-)loading a sheet drops it and re-reads it from the store.
export const peopleKey = (sheetId: string) => [...sheetKey(sheetId), 'people'] as const;

const base = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}/people`;

/** The sheet's people, in the order they were added. */
export function usePeople(sheetId: string, user: string, enabled: boolean) {
  return useQuery({
    queryKey: peopleKey(sheetId),
    queryFn: () => getJson<Person[]>(base(sheetId), user),
    enabled: enabled && sheetId !== '' && user !== '',
  });
}

export function addPerson(sheetId: string, input: PersonInput, user: string) {
  return postJson<Person>(base(sheetId), input, user);
}

export function updatePerson(sheetId: string, id: number, input: PersonInput, user: string) {
  return putJson<Person>(`${base(sheetId)}/${id}`, input, user);
}
