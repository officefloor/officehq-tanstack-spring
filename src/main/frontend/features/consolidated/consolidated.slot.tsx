import { useQueryClient } from '@tanstack/react-query';
import { useCallback, useEffect, useState } from 'react';
import { LiveReads } from '../../api/liveReads';
import { HomePage } from '../../slots/defs/homePage';
import { useSheetFigures } from '../header/header.slot';
import { format } from '../rates/rates';
import { useDescendants } from './consolidated';
import { useFigures } from '../locale/locale';

type Figures = { people: number; due: bigint; overdue: bigint };

// One sheet's own figures, worked exactly as that sheet's header shows them, handed up once read.
function SheetFigures({ sheet, report }: { sheet: string; report: (sheet: string, f: Figures | undefined) => void }) {
  const { people, due, overdue, loaded } = useSheetFigures(sheet);
  const count = people.length;
  useEffect(() => {
    report(sheet, loaded ? { people: count, due, overdue: overdue.total } : undefined);
  }, [sheet, report, loaded, count, due, overdue.total]);
  useEffect(() => () => report(sheet, undefined), [sheet, report]);
  return null;
}

// Consolidated figures over the sheet and all its descendants (the sheets naming it as their parent, and theirs): the
// number of people, and each sheet's due-total and overdue-total as that sheet shows them, added up. A sheet with no
// children shows its own figures. They are the store's figures now, whatever as-of date the screen is set to.
function Consolidated({ sheet }: { sheet: string }) {
  return (
    <LiveReads.Provider value={true}>
      <LiveConsolidated sheet={sheet} />
    </LiveReads.Provider>
  );
}

function LiveConsolidated({ sheet }: { sheet: string }) {
  const fig = useFigures();
  const qc = useQueryClient();
  const descendants = useDescendants(sheet);
  const [ready, setReady] = useState<string[] | undefined>(undefined);
  // Loading the sheet re-reads its descendants; their own data is re-read with them, so the figures are the store's now.
  useEffect(() => {
    if (!descendants.data) return;
    let live = true;
    setReady(undefined);
    const ids = descendants.data;
    Promise.all(ids.map((d) => qc.invalidateQueries({ queryKey: ['sheet', d] }))).then(() => {
      if (live) setReady(ids);
    });
    return () => {
      live = false;
    };
  }, [qc, descendants.data, descendants.dataUpdatedAt]);
  const [figures, setFigures] = useState<Record<string, Figures | undefined>>({});
  const report = useCallback((s: string, f: Figures | undefined) => {
    setFigures((prev) => (prev[s] === f || (prev[s] && f && prev[s]!.people === f.people && prev[s]!.due === f.due && prev[s]!.overdue === f.overdue) ? prev : { ...prev, [s]: f }));
  }, []);
  const sheets = ready ? [sheet, ...ready] : undefined;
  const all = sheets?.map((s) => figures[s]);
  const done = all !== undefined && all.every((f) => f !== undefined);
  const sum = done ? all!.reduce((a, f) => ({ people: a.people + f!.people, due: a.due + f!.due, overdue: a.overdue + f!.overdue }), { people: 0, due: 0n, overdue: 0n }) : undefined;
  return (
    <section data-testid="consolidated">
      {sheets?.map((s) => <SheetFigures key={s} sheet={s} report={report} />)}
      Consolidated — People: <strong data-testid="consolidated-people-count">{sum ? sum.people : ''}</strong>
      {' · '}Due total: <strong data-testid="consolidated-due-total">{sum ? fig(format(sum.due)) : ''}</strong>
      {' · '}Overdue total: <strong data-testid="consolidated-overdue-total">{sum ? fig(format(sum.overdue)) : ''}</strong>
    </section>
  );
}

export const contribution = HomePage.fill({ order: -99, Component: Consolidated });
