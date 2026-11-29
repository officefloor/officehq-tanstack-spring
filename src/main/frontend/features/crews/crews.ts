import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** A person in a crew: their id and name. */
export type CrewPerson = { id: number; name: string };

/** A crew: its name, its lead (null when no longer on the sheet), and its members in the order they were added. */
export type Crew = { id: number; name: string; lead: CrewPerson | null; members: CrewPerson[] };

/** Under ['sheet', id], so loading the sheet re-reads it from the store. */
export const crewsKey = (sheet: string) => ['sheet', sheet, 'crews'] as const;

/** The sheet's crews, in the order they were added. */
export function useCrews(sheet: string) {
  return useQuery({
    queryKey: crewsKey(sheet),
    queryFn: () => getJson<Crew[]>(`/api/sheets/${encodeURIComponent(sheet)}/crews`),
  });
}
