import { useQuery } from '@tanstack/react-query';
import { getJson, postJson } from '../../api/http';
import { sheetKey } from '../sheet/sheetQuery';
import { peopleKey } from '../people/peopleQuery';

/** A member of a crew (never its lead). */
export type CrewMember = { personId: number; name: string };

/** A crew on the sheet: its name, its lead (a person; null and '' once the lead has left the
 *  sheet) and its members, in the order added. */
export type Crew = { id: number; name: string; leadId: number | null; lead: string; members: CrewMember[] };

// Kept under the sheet's key, so (re-)loading a sheet drops it and re-reads it from the store.
export const crewsKey = (sheetId: string) => [...sheetKey(sheetId), 'crews'] as const;

const base = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}/crews`;

/** The sheet's crews, in the order they were added. */
export function useCrews(sheetId: string, user: string, enabled = true) {
  return useQuery({
    queryKey: crewsKey(sheetId),
    queryFn: () => getJson<Crew[]>(base(sheetId), user),
    enabled: enabled && sheetId !== '' && user !== '',
  });
}

/** Add a crew led by a person; the server refuses (422) a blank name and (409) one already taken. */
export function addCrew(sheetId: string, name: string, leadId: number, user: string) {
  return postJson<{ id: number; name: string }>(base(sheetId), { name, leadId }, user);
}

/** Add a person to a crew; the server refuses (409) the crew's lead or a person already in it. */
export function addCrewMember(sheetId: string, crewId: number, personId: number, user: string) {
  return postJson<void>(`${base(sheetId)}/${crewId}/members`, { personId }, user);
}

/** The rows of the people list the signed-in user sees: every person unless `restricted`, then only
 *  the people in `ids` (their own person and the leads and members of the crews it leads or belongs to). */
export type PeopleShown = { restricted: boolean; ids: number[] };

// Kept under the people's key, so any change to the people re-reads it too.
export const peopleShownKey = (sheetId: string) => [...peopleKey(sheetId), 'shown'] as const;

/** Which rows of the people list the signed-in user sees. */
export function usePeopleShown(sheetId: string, user: string, enabled = true) {
  return useQuery({
    queryKey: peopleShownKey(sheetId),
    queryFn: () => getJson<PeopleShown>(`${base(sheetId)}/shown`, user),
    enabled: enabled && sheetId !== '' && user !== '',
  });
}
