import { useCallback, useEffect, useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { SheetBody } from '../../slots/defs/sheetBody';
import { usePeople } from '../people/usePeople';
import { useSheetDueTotal } from '../rates/rates.slot';
import { useSheetOverdue } from '../claims/overdue.slot';
import { format, hundredths } from '../rates/useRates';

/** The ids of the sheet's descendants: the sheets naming it as their parent, theirs, and so on. */
function useDescendants(sheetId: string) {
  return useQuery({
    queryKey: ['sheet', sheetId, 'descendants'],
    queryFn: () => getJson<string[]>(`/api/sheets/${encodeURIComponent(sheetId)}/descendants`),
  });
}

type Figures = { people: number; due: string; overdue: string };

// One sheet's own figures, worked out by the same hooks as its header shows them; renders nothing,
// only reports them to the consolidated panel.
function SheetFigures({ sheetId, onFigures }: { sheetId: string; onFigures: (id: string, f: Figures | null) => void }) {
  const people = usePeople(sheetId);
  const due = useSheetDueTotal(sheetId);
  const overdue = useSheetOverdue(sheetId).total;
  const count = people.data?.length;
  useEffect(() => {
    onFigures(sheetId, count === undefined ? null : { people: count, due, overdue });
  }, [sheetId, count, due, overdue, onFigures]);
  useEffect(() => () => onFigures(sheetId, null), [sheetId, onFigures]);
  return null;
}

// Consolidated figures over the sheet and all its descendants: the number of people, and each
// sheet's due-total and overdue-total (as that sheet shows them) added up. A sheet with no children
// shows its own figures.
function Consolidated({ sheetId }: { sheetId: string; user: string }) {
  const descendants = useDescendants(sheetId);
  const ids = [sheetId, ...(descendants.data ?? [])];
  const [figures, setFigures] = useState<Record<string, Figures | null>>({});
  const onFigures = useCallback((id: string, f: Figures | null) => {
    setFigures((prev) => (prev[id] === f || JSON.stringify(prev[id]) === JSON.stringify(f) ? prev : { ...prev, [id]: f }));
  }, []);
  const each = ids.map((id) => figures[id]);
  const ready = descendants.data !== undefined && each.every((f) => f != null);
  const all = each.filter((f): f is Figures => f != null);
  const sum = (pick: (f: Figures) => string) => format(all.reduce((s, f) => s + hundredths(pick(f)), 0n));
  return (
    <section data-testid="consolidated">
      {ids.map((id) => (
        <SheetFigures key={id} sheetId={id} onFigures={onFigures} />
      ))}
      <p>
        Consolidated people: <strong data-testid="consolidated-people-count">{ready ? all.reduce((n, f) => n + f.people, 0) : ''}</strong>
        {' · '}
        Due total: <strong data-testid="consolidated-due-total">{ready ? sum((f) => f.due) : ''}</strong>
        {' · '}
        Overdue total: <strong data-testid="consolidated-overdue-total">{ready ? sum((f) => f.overdue) : ''}</strong>
      </p>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: -90, Component: Consolidated });
