import { useQuery } from '@tanstack/react-query';
import { useCallback, useEffect, useState } from 'react';
import { useAsOf } from '../../api/asOf';
import { getCurrentJson, getJson } from '../../api/http';
import { SheetView } from '../../slots/defs/sheetView';
import { useSheetOverdue } from '../overdue/overdue.slot';
import type { Person } from '../people/usePeople';
import { useSheetDueTotal } from '../rates/rates.slot';
import { hundredths, money } from '../rates/useRates';
import { Fig } from '../locale/Fig';

/** A sheet's own figures, as its header shows them; null until its people have been read. */
type Figures = { people: number; due: bigint; overdue: bigint } | null;

/** The sheet's descendants (children, their children, ...), under ['sheet', id, 'descendants']. */
function useDescendants(sheetId: string) {
  return useQuery({
    queryKey: ['sheet', sheetId, 'descendants'],
    queryFn: () => getJson<string[]>(`/api/sheets/${encodeURIComponent(sheetId)}/descendants`),
  });
}

/** The people on the sheet as it is now (whatever as-of date the screen shows), under
 *  ['sheet', id, 'people', 'current']. */
function useCurrentPeople(sheetId: string) {
  return useQuery({
    queryKey: ['sheet', sheetId, 'people', 'current'],
    queryFn: () => getCurrentJson<Person[]>(`/api/sheets/${encodeURIComponent(sheetId)}/people`),
  });
}

/** The sheet's totals as the server works them out for the sheet as it is now, under
 *  ['sheet', id, 'totals', 'current']; read only while the screen shows an as-of date. */
function useCurrentTotals(sheetId: string, enabled: boolean) {
  return useQuery({
    queryKey: ['sheet', sheetId, 'totals', 'current'],
    queryFn: () =>
      getCurrentJson<{ dueTotal: string; overdueTotal: string }>(`/api/sheets/${encodeURIComponent(sheetId)}/totals`),
    enabled,
  });
}

/**
 * Works out one sheet's figures as it is now (whatever the as-of date) — the people on it, its due-total and its overdue-total, each as that sheet shows them — and reports them. Shows nothing.
 */
function SheetFigures({ sheetId, report }: { sheetId: string; report: (id: string, f: Figures) => void }) {
  const people = useCurrentPeople(sheetId);
  // while the screen shows an as-of date its figures are of that date, so the sheet's figures as
  // it is now come from the server (nothing can change meanwhile); otherwise they are the live ones
  const asOf = useAsOf() !== '';
  const current = useCurrentTotals(sheetId, asOf).data;
  const liveDue = useSheetDueTotal(sheetId);
  const liveOverdue = useSheetOverdue(sheetId).total;
  const due = asOf ? (current ? hundredths(current.dueTotal) : undefined) : liveDue;
  const overdue = asOf ? (current ? hundredths(current.overdueTotal) : undefined) : liveOverdue;
  const count = people.data?.length;
  useEffect(() => {
    report(
      sheetId,
      count === undefined || due === undefined || overdue === undefined ? null : { people: count, due, overdue },
    );
  }, [report, sheetId, count, due, overdue]);
  return null;
}

/**
 * The consolidated figures over the sheet and all its descendants: the number of people, and the
 * due-total and overdue-total of each sheet as that sheet shows them, added up. A sheet with no
 * children shows its own figures.
 */
function Consolidated({ sheetId }: { sheetId: string }) {
  const descendants = useDescendants(sheetId).data ?? [];
  const sheets = [sheetId, ...descendants];
  const [figures, setFigures] = useState<Record<string, Figures>>({});
  const report = useCallback((id: string, f: Figures) => {
    setFigures((prev) => ({ ...prev, [id]: f }));
  }, []);
  const all = sheets.map((id) => figures[id] ?? null);
  const ready = all.every((f) => f !== null);
  const sum = (pick: (f: NonNullable<Figures>) => bigint) =>
    all.reduce((s, f) => s + (f ? pick(f) : 0n), 0n);
  return (
    <section data-testid="consolidated">
      {sheets.map((id) => (
        <SheetFigures key={id} sheetId={id} report={report} />
      ))}
      <p>
        Consolidated ({sheets.length} sheet{sheets.length === 1 ? '' : 's'}): people{' '}
        <strong data-testid="consolidated-people-count">{ready ? sum((f) => BigInt(f.people)).toString() : ''}</strong>, due
        total <strong data-testid="consolidated-due-total"><Fig v={ready ? money(sum((f) => f.due)) : ''} /></strong>, overdue
        total <strong data-testid="consolidated-overdue-total"><Fig v={ready ? money(sum((f) => f.overdue)) : ''} /></strong>
      </p>
    </section>
  );
}

export const contribution = SheetView.fill({ order: -90, Component: Consolidated });
