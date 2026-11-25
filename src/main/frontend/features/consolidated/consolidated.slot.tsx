import { useFigure } from '../locale/useLocale';
import { useCallback, useEffect, useState } from 'react';
import { useSheetTotals } from '../claims/useSheetTotals';
import { useClaims } from '../claims/useClaims';
import { usePeople } from '../people/usePeople';
import { showHundredths, useRates } from '../rates/useRates';
import { useSettings } from '../settings/useSettings';
import { useSheet } from '../sheet/useSheet';
import { SheetBody } from '../../slots/defs/sheetBody';
import { useDescendants } from './useDescendants';
import { LiveReads } from '../../api/liveReads';

/** One sheet's own figures, as its header shows them (hundredths for the totals). */
type Figures = { people: number; dueTotal: bigint; overdueTotal: bigint };

/** One sheet's own figures: worked out by the same code as its header, once everything they need is read. */
function useOwnFigures(sheetId: string): Figures | undefined {
  const people = usePeople(sheetId);
  const claims = useClaims(sheetId).data;
  const rates = useRates(sheetId).data;
  const settings = useSettings(sheetId).data;
  const sheet = useSheet(sheetId).data;
  const ready = people.data !== undefined && claims !== undefined && rates !== undefined
    && settings !== undefined && sheet !== undefined;
  const { dueTotal, overdueTotal } = useSheetTotals(sheetId);
  return ready ? { people: people.data!.length, dueTotal, overdueTotal } : undefined;
}

/** Reads a descendant sheet's own figures and reports them; shows nothing. */
function DescendantFigures({ sheetId, report }: { sheetId: string; report: (id: string, f: Figures | undefined) => void }) {
  const f = useOwnFigures(sheetId);
  const people = f?.people;
  const due = f?.dueTotal;
  const overdue = f?.overdueTotal;
  useEffect(() => {
    report(sheetId, people === undefined ? undefined : { people, dueTotal: due!, overdueTotal: overdue! });
  }, [sheetId, people, due, overdue, report]);
  useEffect(() => () => report(sheetId, undefined), [sheetId, report]);
  return null;
}

/**
 * The consolidated figures over the sheet and all its descendants (the sheets naming it as their
 * parent, their children, and so on): the number of people, and the due-total and overdue-total,
 * each sheet's as its own header shows it, added up. A sheet with no children shows its own figures.
 */
function ConsolidatedFigures({ sheetId }: { sheetId: string }) {
  const fig = useFigure();
  const own = useOwnFigures(sheetId);
  const descendants = useDescendants(sheetId).data;
  const [reported, setReported] = useState<Record<string, Figures | undefined>>({});
  const report = useCallback((id: string, f: Figures | undefined) => {
    setReported((r) => {
      const was = r[id];
      if (was === f || (was && f && was.people === f.people && was.dueTotal === f.dueTotal
        && was.overdueTotal === f.overdueTotal)) return r;
      return { ...r, [id]: f };
    });
  }, []);

  const all = own && descendants ? [own, ...descendants.map((id) => reported[id])] : [];
  const complete = all.length > 0 && all.every((f) => f !== undefined);
  const sum = complete
    ? (all as Figures[]).reduce((s, f) => ({
      people: s.people + f.people, dueTotal: s.dueTotal + f.dueTotal, overdueTotal: s.overdueTotal + f.overdueTotal,
    }), { people: 0, dueTotal: 0n, overdueTotal: 0n })
    : undefined;

  return (
    <section data-testid="consolidated">
      {(descendants ?? []).map((id) => <DescendantFigures key={id} sheetId={id} report={report} />)}
      Consolidated people: <strong data-testid="consolidated-people-count">{sum ? sum.people : ''}</strong>{' '}
      Consolidated due total:{' '}
      <strong data-testid="consolidated-due-total">{fig(sum ? showHundredths(sum.dueTotal) : '')}</strong>{' '}
      Consolidated overdue total:{' '}
      <strong data-testid="consolidated-overdue-total">{fig(sum ? showHundredths(sum.overdueTotal) : '')}</strong>
    </section>
  );
}

/** The consolidated figures are always of the sheets as they stand now, whatever the as-of date. */
function Consolidated({ sheetId }: { sheetId: string }) {
  return (
    <LiveReads.Provider value={true}>
      <ConsolidatedFigures sheetId={sheetId} />
    </LiveReads.Provider>
  );
}

export const contribution = SheetBody.fill({ order: -9, Component: Consolidated });
