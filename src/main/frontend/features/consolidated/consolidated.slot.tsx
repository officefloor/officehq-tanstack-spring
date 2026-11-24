import { useEffect, useState } from 'react';
import { useIsFetching, useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { useGradeCodes } from '../grades/grades';
import { SheetMain } from '../../slots/defs/sheetMain';
import { STATUSES } from '../summary/summary.slot';

/** The consolidated figures: the people (matching names or aliases counted once), and the due- and
 *  overdue-totals of every person on the tree added up, trimmed once over the whole tree
 *  (plain, two decimals); per grade, the due-totals of the people on it (retired left out) added
 *  up (a grade nobody holds is absent); per status, the count of claims in it; and the settled-,
 *  open- and cut totals of every person on the tree added up, each trimmed once over the tree. */
type Consolidation = {
  people: number;
  dueTotal: string;
  overdueTotal: string;
  gradeDueTotals: Record<string, string>;
  statusCounts: Record<string, number>;
  settledTotal: string;
  openTotal: string;
  cutTotal: string;
};

const isConsolidated = (key: readonly unknown[]) => key[0] === 'sheet' && key[2] === 'consolidated';

/**
 * The consolidated figures over the sheet and all its descendants (the sheets naming it as their
 * parent, theirs, and so on): the people, each counted once, and the due- and overdue-totals of
 * all their people added up, the single highest and lowest figure over the tree left out. A sheet with no children shows its own figures. While the screen has an as-of date they are
 * taken as of it: every sheet of the tree as it stood at the end of that date, that date its today
 * (the server reads the date from the request). They are re-read each time the
 * sheet's other reads settle, so they follow every change made on this screen.
 */
function Consolidated({ sheetId }: { sheetId: string; user: string }) {
  const gradeCodes = useGradeCodes(sheetId);
  const fetching = useIsFetching({
    predicate: (q) => q.queryKey[0] === 'sheet' && !isConsolidated(q.queryKey),
  });
  const [round, setRound] = useState(0);
  useEffect(() => {
    if (fetching === 0) setRound((r) => r + 1);
  }, [fetching]);
  const figures = useQuery({
    queryKey: ['sheet', sheetId, 'consolidated', round],
    queryFn: () => getJson<Consolidation>(`/api/sheets/${encodeURIComponent(sheetId)}/consolidated`),
    placeholderData: (prev, prevQuery) => (prevQuery?.queryKey[1] === sheetId ? prev : undefined),
  }).data;
  return (
    <section data-testid="consolidated">
      <p>
        Consolidated — people:{' '}
        <strong data-testid="consolidated-people-count">{figures ? figures.people : ''}</strong>, due total:{' '}
        <strong data-testid="consolidated-due-total">{figures ? figures.dueTotal : ''}</strong>, overdue
        total:{' '}
        <strong data-testid="consolidated-overdue-total">{figures ? figures.overdueTotal : ''}</strong>, settled
        total:{' '}
        <strong data-testid="consolidated-settled-total">{figures ? figures.settledTotal : ''}</strong>, open
        total:{' '}
        <strong data-testid="consolidated-open-total">{figures ? figures.openTotal : ''}</strong>, cut total:{' '}
        <strong data-testid="consolidated-cut-total">{figures ? figures.cutTotal : ''}</strong>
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
              <td data-testid={`consolidated-grade-${g}-due-total`}>
                {figures ? (figures.gradeDueTotals[g] ?? '0.00') : ''}
              </td>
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
              <td data-testid={`consolidated-status-${s}-count`}>{figures ? (figures.statusCounts[s] ?? 0) : ''}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

export const contribution = SheetMain.fill({ order: 2, Component: Consolidated });
