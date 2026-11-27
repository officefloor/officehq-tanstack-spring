import { useEffect } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** A member of a crew: a person of the sheet (never the crew's lead). */
export type CrewMemberView = { id: number; personId: number; name: string };

/** One of the sheet's crews: a trimmed name (once per sheet), its lead (none, with a blank name, once the lead
 *  was transferred away), its members in the order they were
 *  added, and its due-total: the lead's and the members' due-totals added up, n/a skipped (two decimals). */
export type CrewView = {
  id: number;
  name: string;
  leadId: number | null;
  lead: string;
  members: CrewMemberView[];
  dueTotal: string;
};

export const crewsKey = (sheetId: string) => ['sheet', sheetId, 'crews'] as const;

// The sheet's crews, by name. Keyed under the sheet, so re-loading the sheet re-reads them. A crew's
// due-total follows the people's figures, so it is re-read whenever any other of the sheet's data is.
export function useCrews(sheetId: string) {
  const queryClient = useQueryClient();
  useEffect(
    () =>
      queryClient.getQueryCache().subscribe((event) => {
        if (event.type !== 'updated' || event.action.type !== 'success') return;
        const key = event.query.queryKey;
        if (key[0] === 'sheet' && key[1] === sheetId && key[2] !== 'crews') {
          void queryClient.invalidateQueries({ queryKey: crewsKey(sheetId) });
        }
      }),
    [queryClient, sheetId],
  );
  return useQuery({
    queryKey: crewsKey(sheetId),
    queryFn: () => getJson<CrewView[]>(`/api/sheets/${encodeURIComponent(sheetId)}/crews`),
  });
}
