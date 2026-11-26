import { useFigure } from '../locale/useLocale';
import { useCallback, useEffect, useState } from 'react';
import type { Status } from '../claims/useSheetTotals';
import { STATUSES, gradeDueTotals, statusCounts, useSheetTotals } from '../claims/useSheetTotals';
import { useClaims } from '../claims/useClaims';
import type { Grade } from '../people/usePeople';
import { GRADES, usePeople } from '../people/usePeople';
import { showHundredths, useRates } from '../rates/useRates';
import { useFloor, useLate, useSettings } from '../settings/useSettings';
import { useSheet, useSheetToday } from '../sheet/useSheet';
import { SheetBody } from '../../slots/defs/sheetBody';
import { useDescendants } from './useDescendants';

/**
 * One sheet's own figures, as its header shows them (hundredths for the totals), with its summary's
 * per-grade due-totals and per-status claim counts.
 */
type Figures = {
  people: number; dueTotal: bigint; overdueTotal: bigint;
  grades: Record<Grade, bigint>; statuses: Record<Status, number>;
};

/** Whether two sheets' figures are the same. */
function same(a: Figures, b: Figures): boolean {
  return a.people === b.people && a.dueTotal === b.dueTotal && a.overdueTotal === b.overdueTotal
    && GRADES.every((g) => a.grades[g] === b.grades[g]) && STATUSES.every((st) => a.statuses[st] === b.statuses[st]);
}

/** One sheet's own figures: worked out by the same code as its header, once everything they need is read. */
function useOwnFigures(sheetId: string): Figures | undefined {
  const people = usePeople(sheetId);
  const claims = useClaims(sheetId).data;
  const rates = useRates(sheetId).data;
  const settings = useSettings(sheetId).data;
  const sheet = useSheet(sheetId).data;
  const ready = people.data !== undefined && claims !== undefined && rates !== undefined
    && settings !== undefined && sheet !== undefined;
  const today = useSheetToday(sheetId);
  const floor = useFloor(sheetId);
  const late = useLate(sheetId, today);
  const { dueTotal, overdueTotal } = useSheetTotals(sheetId);
  if (!ready) return undefined;
  return {
    people: people.data!.length, dueTotal, overdueTotal,
    grades: gradeDueTotals(people.data!, claims!, rates, today, floor, late),
    statuses: statusCounts(claims!),
  };
}

/** Reads a descendant sheet's own figures and reports them; shows nothing. */
function DescendantFigures({ sheetId, report }: { sheetId: string; report: (id: string, f: Figures | undefined) => void }) {
  const f = useOwnFigures(sheetId);
  useEffect(() => {
    report(sheetId, f);
  }, [sheetId, f, report]);
  useEffect(() => () => report(sheetId, undefined), [sheetId, report]);
  return null;
}

/**
 * The consolidated figures over the sheet and all its descendants (the sheets naming it as their
 * parent, their children, and so on): the number of people, and the due-total and overdue-total,
 * each sheet's as its own header shows it, added up; and per grade, the due-totals of the people on it
 * (retired people left out), and per status, the count of claims in it, each sheet's as its own summary
 * shows it, added up. A sheet with no children shows its own figures.
 */
function ConsolidatedFigures({ sheetId }: { sheetId: string }) {
  const fig = useFigure();
  const own = useOwnFigures(sheetId);
  const descendants = useDescendants(sheetId).data;
  const [reported, setReported] = useState<Record<string, Figures | undefined>>({});
  const report = useCallback((id: string, f: Figures | undefined) => {
    setReported((r) => {
      const was = r[id];
      if (was === f || (was && f && same(was, f))) return r;
      return { ...r, [id]: f };
    });
  }, []);

  const all = own && descendants ? [own, ...descendants.map((id) => reported[id])] : [];
  const complete = all.length > 0 && all.every((f) => f !== undefined);
  const sum = complete
    ? (all as Figures[]).reduce((s, f) => ({
      people: s.people + f.people, dueTotal: s.dueTotal + f.dueTotal, overdueTotal: s.overdueTotal + f.overdueTotal,
      grades: Object.fromEntries(GRADES.map((g) => [g, s.grades[g] + f.grades[g]])) as Record<Grade, bigint>,
      statuses: Object.fromEntries(STATUSES.map((st) => [st, s.statuses[st] + f.statuses[st]])) as Record<Status, number>,
    }), {
      people: 0, dueTotal: 0n, overdueTotal: 0n,
      grades: Object.fromEntries(GRADES.map((g) => [g, 0n])) as Record<Grade, bigint>,
      statuses: Object.fromEntries(STATUSES.map((st) => [st, 0])) as Record<Status, number>,
    })
    : undefined;

  return (
    <section data-testid="consolidated">
      {(descendants ?? []).map((id) => <DescendantFigures key={id} sheetId={id} report={report} />)}
      Consolidated people: <strong data-testid="consolidated-people-count">{sum ? sum.people : ''}</strong>{' '}
      Consolidated due total:{' '}
      <strong data-testid="consolidated-due-total">{fig(sum ? showHundredths(sum.dueTotal) : '')}</strong>{' '}
      Consolidated overdue total:{' '}
      <strong data-testid="consolidated-overdue-total">{fig(sum ? showHundredths(sum.overdueTotal) : '')}</strong>
      {GRADES.map((g) => (
        <span key={g}>
          {' '}Consolidated grade {g} due total:{' '}
          <strong data-testid={`consolidated-grade-${g}-due-total`}>{fig(sum ? showHundredths(sum.grades[g]) : '')}</strong>
        </span>
      ))}
      {STATUSES.map((st) => (
        <span key={st}>
          {' '}Consolidated {st}:{' '}
          <strong data-testid={`consolidated-status-${st}-count`}>{sum ? sum.statuses[st] : ''}</strong>
        </span>
      ))}
    </section>
  );
}

/**
 * The consolidated figures follow the screen's as-of date: with one set, every sheet of the tree is
 * read as it stood at the end of that date, with the date as its today.
 */
export const contribution = SheetBody.fill({ order: -9, Component: ConsolidatedFigures });
