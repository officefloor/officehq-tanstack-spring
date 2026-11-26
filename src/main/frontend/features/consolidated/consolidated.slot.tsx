import { useFigure } from '../locale/useLocale';
import { useCallback, useEffect, useState } from 'react';
import type { Status } from '../claims/useSheetTotals';
import { STATUSES, gradeDueTotals, statusCounts, trimmedSum, useSheetTotals } from '../claims/useSheetTotals';
import { useClaims } from '../claims/useClaims';
import type { Grade } from '../people/usePeople';
import { GRADES, useGradeEntries, usePeople } from '../people/usePeople';
import { showHundredths, useRates } from '../rates/useRates';
import { useFloor, useLate, useSettings } from '../settings/useSettings';
import { useSheet, useSheetToday } from '../sheet/useSheet';
import { SheetBody } from '../../slots/defs/sheetBody';
import { cutFiguresOf, usePools } from '../pools/usePools';
import { useDescendants } from './useDescendants';

/**
 * One sheet's own figures: each person's names (their name and aliases, as names are compared), the
 * people's due-totals (n/a left out) and overdue-totals untrimmed, in hundredths, with its summary's
 * per-grade due-totals and per-status claim counts.
 */
type Figures = {
  names: string[][]; dueFigures: bigint[]; overdueFigures: bigint[];
  settledFigures: bigint[]; openFigures: bigint[]; cutFigures: bigint[];
  grades: Record<Grade, bigint>; statuses: Record<Status, number>;
};

/** A name as names are compared: trimmed, ignoring case. */
const nameKey = (name: string) => name.trim().toLowerCase();

const sameList = <T,>(a: T[], b: T[]) => a.length === b.length && a.every((x, i) => x === b[i]);

/** Whether two sheets' figures are the same. */
function same(a: Figures, b: Figures): boolean {
  return sameList(a.dueFigures, b.dueFigures) && sameList(a.overdueFigures, b.overdueFigures)
    && sameList(a.settledFigures, b.settledFigures) && sameList(a.openFigures, b.openFigures)
    && sameList(a.cutFigures, b.cutFigures)
    && a.names.length === b.names.length && a.names.every((n, i) => sameList(n, b.names[i]))
    && sameList(Object.keys(a.grades), Object.keys(b.grades))
    && Object.keys(a.grades).every((g) => a.grades[g] === b.grades[g]) && STATUSES.every((st) => a.statuses[st] === b.statuses[st]);
}

/**
 * How many people there are across the tree, each counted once: people whose names or aliases match
 * (as names are compared) are one person, and so are people linked through others.
 */
function distinctPeople(names: string[][]): number {
  const parent = names.map((_, i) => i);
  const find = (i: number): number => (parent[i] === i ? i : (parent[i] = find(parent[i])));
  const owner = new Map<string, number>();
  names.forEach((keys, i) => {
    for (const k of keys) {
      const o = owner.get(k);
      if (o === undefined) owner.set(k, i);
      else parent[find(i)] = find(o);
    }
  });
  return names.filter((_, i) => find(i) === i).length;
}

/** One sheet's own figures: worked out by the same code as its header, once everything they need is read. */
function useOwnFigures(sheetId: string): Figures | undefined {
  const people = usePeople(sheetId);
  const claims = useClaims(sheetId).data;
  const rates = useRates(sheetId).data;
  const settings = useSettings(sheetId).data;
  const sheet = useSheet(sheetId).data;
  const grades = useGradeEntries(sheetId).data;
  const pools = usePools(sheetId).data;
  const ready = people.data !== undefined && claims !== undefined && rates !== undefined && pools !== undefined
    && settings !== undefined && sheet !== undefined && grades !== undefined;
  const today = useSheetToday(sheetId);
  const floor = useFloor(sheetId);
  const late = useLate(sheetId, today);
  const { dueFigures, overdueFigures, settledFigures, openFigures } = useSheetTotals(sheetId);
  if (!ready) return undefined;
  return {
    names: people.data!.map((p) => [...new Set([p.name, ...(p.aliases ?? [])].map(nameKey))]),
    dueFigures, overdueFigures, settledFigures, openFigures,
    cutFigures: cutFiguresOf(pools!, people.data!),
    grades: gradeDueTotals(people.data!, claims!, rates, today, floor, late, grades!.map((g) => g.grade)),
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
 * parent, their children, and so on): the number of people, each counted once across the tree (people
 * whose names or aliases match, as names are compared, are one person); the due-total, overdue-total,
 * settled-total, open-total and cut total,
 * the trim rule applied once over all people of the tree (see {@link trimmedSum}); and per grade, the due-totals of the people on it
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
      names: [...s.names, ...f.names],
      dueFigures: [...s.dueFigures, ...f.dueFigures], overdueFigures: [...s.overdueFigures, ...f.overdueFigures],
      settledFigures: [...s.settledFigures, ...f.settledFigures], openFigures: [...s.openFigures, ...f.openFigures],
      cutFigures: [...s.cutFigures, ...f.cutFigures],
      grades: Object.fromEntries([...new Set([...Object.keys(s.grades), ...Object.keys(f.grades)])]
        .map((g) => [g, (s.grades[g] ?? 0n) + (f.grades[g] ?? 0n)])) as Record<Grade, bigint>,
      statuses: Object.fromEntries(STATUSES.map((st) => [st, s.statuses[st] + f.statuses[st]])) as Record<Status, number>,
    }), {
      names: [], dueFigures: [], overdueFigures: [], settledFigures: [], openFigures: [], cutFigures: [],
      grades: {} as Record<Grade, bigint>,
      statuses: Object.fromEntries(STATUSES.map((st) => [st, 0])) as Record<Status, number>,
    })
    : undefined;
  const totals = sum && {
    people: distinctPeople(sum.names),
    dueTotal: trimmedSum(sum.dueFigures),
    overdueTotal: trimmedSum(sum.overdueFigures),
    settledTotal: trimmedSum(sum.settledFigures),
    openTotal: trimmedSum(sum.openFigures),
    cutTotal: trimmedSum(sum.cutFigures),
  };

  return (
    <section data-testid="consolidated">
      {(descendants ?? []).map((id) => <DescendantFigures key={id} sheetId={id} report={report} />)}
      Consolidated people: <strong data-testid="consolidated-people-count">{totals ? totals.people : ''}</strong>{' '}
      Consolidated due total:{' '}
      <strong data-testid="consolidated-due-total">{fig(totals ? showHundredths(totals.dueTotal) : '')}</strong>{' '}
      Consolidated overdue total:{' '}
      <strong data-testid="consolidated-overdue-total">{fig(totals ? showHundredths(totals.overdueTotal) : '')}</strong>{' '}
      Consolidated settled total:{' '}
      <strong data-testid="consolidated-settled-total">{fig(totals ? showHundredths(totals.settledTotal) : '')}</strong>{' '}
      Consolidated open total:{' '}
      <strong data-testid="consolidated-open-total">{fig(totals ? showHundredths(totals.openTotal) : '')}</strong>{' '}
      Consolidated cut total:{' '}
      <strong data-testid="consolidated-cut-total">{fig(totals ? showHundredths(totals.cutTotal) : '')}</strong>
      {(sum ? Object.keys(sum.grades) : (own ? Object.keys(own.grades) : GRADES)).map((g) => (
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
