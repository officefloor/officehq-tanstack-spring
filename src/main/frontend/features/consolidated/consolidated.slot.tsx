import { useEffect, useState } from 'react';
import { useIsFetching, useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { SheetMain } from '../../slots/defs/sheetMain';

/** The consolidated figures: the people, and each sheet's due- and overdue-totals added up
 *  (plain, two decimals). */
type Consolidation = { people: number; dueTotal: string; overdueTotal: string };

const isConsolidated = (key: readonly unknown[]) => key[0] === 'sheet' && key[2] === 'consolidated';

/**
 * The consolidated figures over the sheet and all its descendants (the sheets naming it as their
 * parent, theirs, and so on): the people, and the due- and overdue-totals each sheet shows, added
 * up. A sheet with no children shows its own figures. While the screen has an as-of date they are
 * taken as of it: every sheet of the tree as it stood at the end of that date, that date its today
 * (the server reads the date from the request). They are re-read each time the
 * sheet's other reads settle, so they follow every change made on this screen.
 */
function Consolidated({ sheetId }: { sheetId: string; user: string }) {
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
        <strong data-testid="consolidated-overdue-total">{figures ? figures.overdueTotal : ''}</strong>
      </p>
    </section>
  );
}

export const contribution = SheetMain.fill({ order: 2, Component: Consolidated });
