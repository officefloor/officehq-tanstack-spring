import { useEffect } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { useAsOf } from '../../api/asOf';
import { usePreview } from '../../api/preview';
import { SheetBody } from '../../slots/defs/sheetBody';
import { STATUSES } from '../summary/summary.slot';
import { useGradeCodes } from '../grades/useGrades';

type ConsolidatedView = {
  people: number;
  dueTotal: string;
  overdueTotal: string;
  gradeDueTotals: Record<string, string>;
  statusCounts: Record<string, number>;
  overdueCount: number;
  settledTotal: string;
  openTotal: string;
  cutTotal: string;
};

/**
 * The consolidated figures of the sheet and all its descendants, as the store holds them now — or,
 * while the screen is shown as of a date, every sheet of the tree as it stood at the end of that day.
 */
export function useConsolidated(sheetId: string) {
  const asOf = useAsOf();
  const preview = usePreview();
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
    queryKey: ['consolidated', sheetId, asOf, preview],
    queryFn: () => getJson<ConsolidatedView>(`/api/consolidated/${encodeURIComponent(sheetId)}`),
  });
}

// Consolidated figures over the sheet and all its descendants: the number of people, and each
// sheet's due-total and overdue-total (as that sheet shows them) added up. A sheet with no children
// shows its own figures. The settled-total, open-total and cut total over every person of the tree,
// trimmed once (the single highest and lowest left out when three or more). Per grade: the due-totals of the people on it (retired people left out) added
// up over the tree. Per status: how many claims of the tree have it.
function Consolidated({ sheetId }: { sheetId: string; user: string }) {
  const sheetGrades = useGradeCodes(sheetId);
  const data = useConsolidated(sheetId).data;
  // The sheet's own grades, then any other a sheet of the tree has.
  const gradeCodes = [...sheetGrades, ...Object.keys(data?.gradeDueTotals ?? {}).filter((g) => !sheetGrades.includes(g))];
  return (
    <section data-testid="consolidated">
      <p>
        Consolidated people: <strong data-testid="consolidated-people-count">{data ? data.people : ''}</strong>
        {' · '}
        Due total: <strong data-testid="consolidated-due-total">{data ? data.dueTotal : ''}</strong>
        {' · '}
        Overdue total: <strong data-testid="consolidated-overdue-total">{data ? data.overdueTotal : ''}</strong>
        {' · '}
        Settled total: <strong data-testid="consolidated-settled-total">{data ? data.settledTotal : ''}</strong>
        {' · '}
        Open total: <strong data-testid="consolidated-open-total">{data ? data.openTotal : ''}</strong>
        {' · '}
        Cut total: <strong data-testid="consolidated-cut-total">{data ? data.cutTotal : ''}</strong>
      </p>
      <table data-testid="consolidated-grades">
        <thead>
          <tr>
            <th>Grade</th>
            <th>Due total</th>
          </tr>
        </thead>
        <tbody>
          {gradeCodes.map((g) => (
            <tr key={g} data-testid={`consolidated-grade-${g}`}>
              <td>{g}</td>
              <td data-testid={`consolidated-grade-${g}-due-total`}>{data ? (data.gradeDueTotals[g] ?? '0.00') : ''}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <table data-testid="consolidated-statuses">
        <thead>
          <tr>
            <th>Status</th>
            <th>Claims</th>
          </tr>
        </thead>
        <tbody>
          {STATUSES.map((s) => (
            <tr key={s} data-testid={`consolidated-status-${s}`}>
              <td>{s}</td>
              <td data-testid={`consolidated-status-${s}-count`}>{data ? (data.statusCounts[s] ?? 0) : ''}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: -90, Component: Consolidated });
