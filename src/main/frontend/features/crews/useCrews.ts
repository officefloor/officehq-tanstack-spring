import { useMutation, useQuery } from '@tanstack/react-query';
import { getJson, postJson } from '../../api/http';
import { queryClient } from '../../query/queryClient';

/** A person of a crew: their id and name. */
export type CrewPerson = { id: number; name: string };
/** A crew: its name, its lead (null only when the lead is no longer on the sheet) and its members in the order added. */
export type Crew = { id: number; name: string; lead: CrewPerson | null; members: CrewPerson[] };

const crewsPath = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}/crews`;
const crewsKey = (sheetId: string) => ['sheet', sheetId, 'crews'];

/** The sheet's crews, in the order they were added, under ['sheet', id, 'crews']. */
export function useCrews(sheetId: string) {
  return useQuery({ queryKey: crewsKey(sheetId), queryFn: () => getJson<Crew[]>(crewsPath(sheetId)) });
}

/** Add a crew with its lead; a blank name or no lead (400), or a name already used (409) is refused. */
export function useAddCrew(sheetId: string) {
  return useMutation({
    mutationFn: (c: { name: string; leadId: number | null }) => postJson<void>(crewsPath(sheetId), c),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: crewsKey(sheetId) });
    },
  });
}

/** Add a member to a crew; its lead, or a person already in it (409), is refused. */
export function useAddCrewMember(sheetId: string, crewId: number) {
  return useMutation({
    mutationFn: (personId: number | null) => postJson<void>(`${crewsPath(sheetId)}/${crewId}/members`, { personId }),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: crewsKey(sheetId) });
    },
  });
}
