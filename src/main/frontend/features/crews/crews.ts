import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { useCurrentSheet } from '../session/session';

// The sheet's crews, in the order they were added. Each has a name, a lead (a person of the sheet) and
// members (other people, in the order added); its due-total is the lead's and the members' due-totals
// added up, an n/a due-total skipped (worked out by the server).

export type CrewMemberRow = { personId: number; name: string };
export type CrewRow = { id: number; name: string; leadId: number | null; lead: string; members: CrewMemberRow[]; dueTotal: string };

export const crewsKey = (sheet: string) => ['sheet', sheet, 'crews'] as const;

export function useCrews() {
  const [sheet] = useCurrentSheet();
  return useQuery({
    queryKey: crewsKey(sheet),
    queryFn: () => getJson<CrewRow[]>(`/api/sheets/${encodeURIComponent(sheet)}/crews`),
    enabled: sheet !== '',
  });
}
