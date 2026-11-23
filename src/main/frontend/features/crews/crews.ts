import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** A person in a crew: their id and name. */
export type CrewPerson = { personId: number; name: string };

/** A crew: its name, its lead, and its members in the order they were added. */
export type Crew = { name: string; lead: CrewPerson; members: CrewPerson[] };

/** The query key for the sheet's crews; loading the sheet resets everything under ['sheet', id]. */
export const crewsKey = (sheetId: string) => ['sheet', sheetId, 'crews'] as const;

/** The sheet's crews, by name. */
export function useCrews(sheetId: string) {
  return useQuery({
    queryKey: crewsKey(sheetId),
    queryFn: () => getJson<Crew[]>(`/api/sheets/${encodeURIComponent(sheetId)}/crews`),
  });
}
