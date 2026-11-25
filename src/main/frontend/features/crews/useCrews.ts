import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** A person in a crew: their id and current name. */
export type CrewPerson = { id: number; name: string };

/** One of the sheet's crews: its lead and its members, in the order added. */
export type Crew = { id: number; name: string; lead: CrewPerson; members: CrewPerson[] };

export const crewsKey = (sheetId: string) => ['sheet', sheetId, 'crews'] as const;

/** The sheet's crews, in the order they were added. */
export function useCrews(sheetId: string) {
  return useQuery({
    queryKey: crewsKey(sheetId),
    queryFn: () => getJson<Crew[]>(`/api/sheets/${encodeURIComponent(sheetId)}/crews`),
  });
}
