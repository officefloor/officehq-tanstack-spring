import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useSubmitMutation } from '../../api/useSubmitMutation';
import { getJson, postJson } from '../../api/http';
import { useCurrentUser } from '../session/session';

/** A crew member: the person and their name. */
export type CrewMember = { personId: number; name: string };

/** A crew: its name, its lead (id and name), its members in the order they joined, and its
 *  due-total (two decimals): the lead's and the members' due-totals added up, n/a skipped. */
export type Crew = { name: string; leadId: number; lead: string; members: CrewMember[]; dueTotal: string };

const crewsPath = (sheet: string) => `/api/sheets/${encodeURIComponent(sheet)}/crews`;

/** The sheet's crews, in the order they were added. */
export function useCrews(sheet: string) {
  return useQuery({
    queryKey: ['crews', sheet],
    queryFn: () => getJson<Crew[]>(crewsPath(sheet)),
  });
}

/** Add a crew (its name trimmed) with a lead; a blank name or one the sheet already has is refused. */
export function useAddCrew(sheet: string) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: (c: { name: string; leadId: number }) => postJson<{ name: string }>(crewsPath(sheet), { user, ...c }),
    onSuccess: () => {
      // a crew is also a pool
      client.invalidateQueries({ queryKey: ['crews', sheet] });
      client.invalidateQueries({ queryKey: ['pools', sheet] });
    },
  });
}

/** Add a person to the crew; its lead, or a person already in it, is refused. */
export function useAddCrewMember(sheet: string, crew: string) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: (personId: number) => postJson<void>(`${crewsPath(sheet)}/members`, { user, crew, personId }),
    onSuccess: () => {
      // a crew is also a pool
      client.invalidateQueries({ queryKey: ['crews', sheet] });
      client.invalidateQueries({ queryKey: ['pools', sheet] });
    },
  });
}
