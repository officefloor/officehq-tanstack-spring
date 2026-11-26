import { useEffect } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { SheetBody } from '../../slots/defs/sheetBody';

type ConsolidatedView = { people: number; dueTotal: string; overdueTotal: string };

/**
 * The consolidated figures of the sheet and all its descendants, as the store holds them now. Read
 * from outside `/api/sheets/<id>`, so they stay live while the screen is shown as of a date.
 */
function useConsolidated(sheetId: string) {
  const queryClient = useQueryClient();
  // Any other figure on the screen re-read (after a change made anywhere) re-reads these too.
  useEffect(
    () =>
      queryClient.getQueryCache().subscribe((e) => {
        if (e.type === 'updated' && e.action.type === 'success' && e.query.queryKey[0] !== 'consolidated') {
          void queryClient.invalidateQueries({ queryKey: ['consolidated', sheetId] });
        }
      }),
    [queryClient, sheetId],
  );
  return useQuery({
    queryKey: ['consolidated', sheetId],
    queryFn: () => getJson<ConsolidatedView>(`/api/consolidated/${encodeURIComponent(sheetId)}`),
  });
}

// Consolidated figures over the sheet and all its descendants: the number of people, and each
// sheet's due-total and overdue-total (as that sheet shows them) added up. A sheet with no children
// shows its own figures.
function Consolidated({ sheetId }: { sheetId: string; user: string }) {
  const data = useConsolidated(sheetId).data;
  return (
    <section data-testid="consolidated">
      <p>
        Consolidated people: <strong data-testid="consolidated-people-count">{data ? data.people : ''}</strong>
        {' · '}
        Due total: <strong data-testid="consolidated-due-total">{data ? data.dueTotal : ''}</strong>
        {' · '}
        Overdue total: <strong data-testid="consolidated-overdue-total">{data ? data.overdueTotal : ''}</strong>
      </p>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: -90, Component: Consolidated });
