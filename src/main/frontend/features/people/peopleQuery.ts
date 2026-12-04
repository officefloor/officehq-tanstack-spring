import { useQuery } from '@tanstack/react-query';
import { getJson, postJson, putJson } from '../../api/http';
import { sheetKey } from '../sheet/sheetQuery';

export const GRADES = ['A', 'B', 'C'] as const;

/** A person on a sheet as the store holds it; `version` goes up with every save. A person with a
 *  retirement date (`retiredFrom`, yyyy-MM-dd) counts as retired, whatever the date. */
export type Person = {
  id: number;
  name: string;
  grade: string;
  version: number;
  retired: boolean;
  retiredFrom: string | null;
  held: boolean;
};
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

/** Save an edit made to `version` of the person; refused (412) when someone saved it since. */
export function updatePerson(sheetId: string, id: number, version: number, input: PersonInput, user: string) {
  return putJson<Person>(`${base(sheetId)}/${id}`, { ...input, version }, user);
}

/** Put the person on hold (true) or take them off it (false); refused (409) when already so. */
export function holdPerson(sheetId: string, id: number, held: boolean, user: string) {
  return postJson<Person>(`${base(sheetId)}/${id}/${held ? 'hold' : 'release'}`, {}, user);
}

/** Retire the person from a date ('' for the sheet's today). */
export function retirePerson(sheetId: string, id: number, from: string, user: string) {
  return postJson<Person>(`${base(sheetId)}/${id}/retire`, { from: from === '' ? null : from }, user);
}
