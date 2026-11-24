import { useQuery } from '@tanstack/react-query';
import { asUser, getJson, postJson } from '../../api/http';
import { useCurrentUser } from '../session/session';
import { sheetKey } from '../sheet/sheet';

export type CrewPerson = { id: number; name: string };

/** One of the sheet's crews: a unique trimmed name, its lead (null once the lead left the sheet), and
 *  its members in the order added (the lead is never one of them). */
export type Crew = { id: number; name: string; lead: CrewPerson | null; members: CrewPerson[] };

/** Under the sheet's key, so loading the sheet re-reads its crews. */
export const crewsKey = (sheetId: string) => [...sheetKey(sheetId), 'crews'] as const;

const base = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}/crews`;

/** Adds a crew led by a person; the server trims the name and refuses a blank one and one already taken. */
export function addCrew(sheetId: string, name: string, leadId: number | null, user: string): Promise<unknown> {
  return postJson(base(sheetId), { name, leadId }, asUser(user));
}

/** Adds a person to a crew; the server refuses the crew's lead and a person already in it. */
export function addCrewMember(sheetId: string, crewId: number, personId: number | null, user: string): Promise<unknown> {
  return postJson(`${base(sheetId)}/${crewId}/members`, { personId }, asUser(user));
}

/** The sheet's crews in the order they were added. */
export function useCrews(sheetId: string) {
  const [user] = useCurrentUser();
  return useQuery({
    queryKey: crewsKey(sheetId),
    queryFn: () => getJson<Crew[]>(base(sheetId), asUser(user)),
    enabled: sheetId !== '' && user !== '',
  });
}

/** A crew's due-total in hundredths: its lead's and members' due-totals added up, n/a skipped. */
export function crewDueCents(crew: Crew, dueById: Map<number, bigint | undefined>): bigint {
  let cents = 0n;
  for (const p of [...(crew.lead ? [crew.lead] : []), ...crew.members]) cents += dueById.get(p.id) ?? 0n;
  return cents;
}
