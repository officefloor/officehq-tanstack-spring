import { useCallback, useEffect, useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { SheetMain } from '../../slots/defs/sheetMain';
import { usePeople } from '../people/people';
import { showHundredths } from '../rates/rates';
import { useSheetDueTotal } from '../rates/rates.slot';
import { useSheetOverdue } from '../terms/terms.slot';

/** One sheet's own figures, as its header shows them. */
type Figures = { people: number; due: bigint; overdue: bigint };

/** The sheet's id and its descendants' ids (the sheet first), as the parent links stand now. */
function useConsolidation(sheetId: string) {
  return useQuery({
    queryKey: ['sheet', sheetId, 'consolidation'],
    queryFn: () => getJson<string[]>(`/api/sheets/${encodeURIComponent(sheetId)}/consolidation`),
  });
}

/** Reads one sheet's own figures, each worked out as that sheet shows it, and reports them. */
function SheetFigures({
  sheetId,
  user,
  onFigures,
}: {
  sheetId: string;
  user: string;
  onFigures: (sheetId: string, figures: Figures | null) => void;
}) {
  const people = usePeople(sheetId);
  const due = useSheetDueTotal(sheetId, user);
  const overdue = useSheetOverdue(sheetId, user).total;
  const count = people.data?.length;
  useEffect(() => {
    onFigures(sheetId, count === undefined ? null : { people: count, due, overdue });
  }, [sheetId, count, due, overdue, onFigures]);
  useEffect(() => () => onFigures(sheetId, null), [sheetId, onFigures]);
  return null;
}

/**
 * The consolidated figures over the sheet and all its descendants (the sheets naming it as their
 * parent, theirs, and so on): the people, and the due- and overdue-totals each sheet shows, added
 * up. A sheet with no children shows its own figures.
 */
function Consolidated({ sheetId, user }: { sheetId: string; user: string }) {
  const tree = useConsolidation(sheetId).data;
  const [figures, setFigures] = useState<Record<string, Figures | null>>({});
  const onFigures = useCallback((id: string, f: Figures | null) => {
    setFigures((prev) => (prev[id] === f ? prev : { ...prev, [id]: f }));
  }, []);

  const ids = tree ?? [];
  const all = ids.map((id) => figures[id]);
  const ready = tree !== undefined && all.every((f) => f != null);
  let people = 0;
  let due = 0n;
  let overdue = 0n;
  if (ready) {
    for (const f of all) {
      people += f!.people;
      due += f!.due;
      overdue += f!.overdue;
    }
  }
  return (
    <section data-testid="consolidated">
      {ids.map((id) => (
        <SheetFigures key={id} sheetId={id} user={user} onFigures={onFigures} />
      ))}
      <p>
        Consolidated — people:{' '}
        <strong data-testid="consolidated-people-count">{ready ? people : ''}</strong>, due total:{' '}
        <strong data-testid="consolidated-due-total">{ready ? showHundredths(due) : ''}</strong>, overdue
        total:{' '}
        <strong data-testid="consolidated-overdue-total">{ready ? showHundredths(overdue) : ''}</strong>
      </p>
    </section>
  );
}

export const contribution = SheetMain.fill({ order: 2, Component: Consolidated });
