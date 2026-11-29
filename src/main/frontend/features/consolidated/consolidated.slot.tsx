import { useQueryClient } from '@tanstack/react-query';
import { useCallback, useEffect, useState, type ReactNode } from 'react';
import { HomePage } from '../../slots/defs/homePage';
import { useSheetFigures } from '../header/header.slot';
import { format } from '../rates/rates';
import { trimmedSum } from '../rates/due.slot';
import { useDescendants } from './consolidated';
import { useFigures } from '../locale/locale';
import { useGrades, type Grade } from '../people/people';
import { STATUSES } from '../summary/summary.slot';

type Status = (typeof STATUSES)[number];
type Figures = {
  people: string[][];
  due: bigint[];
  overdue: bigint[];
  settled: bigint[];
  open: bigint[];
  cut: bigint[];
  overdueCount: number;
  grades: Record<Grade, bigint>;
  statuses: Record<Status, number>;
};

const sameList = <T,>(a: T[], b: T[]) => a.length === b.length && a.every((x, i) => x === b[i]);
/** Whether two sets of per-grade figures hold the same grades with the same figures. */
const sameGrades = (a: Record<Grade, bigint>, b: Record<Grade, bigint>) =>
  Object.keys(a).length === Object.keys(b).length && Object.keys(a).every((g) => a[g] === b[g]);
const sameFigures = (a: Figures, b: Figures) =>
  sameList(a.people.map((k) => k.join('\n')), b.people.map((k) => k.join('\n'))) &&
  sameList(a.due, b.due) &&
  sameList(a.overdue, b.overdue) &&
  sameList(a.settled, b.settled) &&
  sameList(a.open, b.open) &&
  sameList(a.cut, b.cut) &&
  a.overdueCount === b.overdueCount &&
  sameGrades(a.grades, b.grades) &&
  STATUSES.every((st) => a.statuses[st] === b.statuses[st]);

// One sheet's own figures, worked exactly as that sheet's header shows them, handed up once read.
function SheetFigures({ sheet, report }: { sheet: string; report: (sheet: string, f: Figures | undefined) => void }) {
  const { dueFigures, overdueFigures, settledFigures, openFigures, cutFigures, nameKeys, gradeDue, statusCount, overdue, loaded } = useSheetFigures(sheet);
  const overdueCount = overdue.count;
  const peopleKey = nameKeys.map((k) => k.join('\n')).join('\t');
  const dueKey = dueFigures.join(',');
  const overdueKey = overdueFigures.join(',');
  const splitKey = [settledFigures.join(','), openFigures.join(','), cutFigures.join(',')].join(';');
  const gradeKey = Object.entries(gradeDue).map(([g, d]) => `${g}=${d}`).join(',');
  const statusKey = STATUSES.map((st) => statusCount[st]).join(',');
  useEffect(() => {
    report(sheet, loaded ? { people: nameKeys, due: dueFigures, overdue: overdueFigures, settled: settledFigures, open: openFigures, cut: cutFigures, overdueCount, grades: gradeDue, statuses: statusCount } : undefined);
    // The figures are fresh objects each render; their keys stand in for them.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [sheet, report, loaded, peopleKey, dueKey, overdueKey, splitKey, overdueCount, gradeKey, statusKey]);
  useEffect(() => () => report(sheet, undefined), [sheet, report]);
  return null;
}

/** Per-grade figures added up, grade by grade: a grade one side lacks counts 0 there. */
function addGrades(a: Record<Grade, bigint>, b: Record<Grade, bigint>): Record<Grade, bigint> {
  const sum: Record<Grade, bigint> = { ...a };
  for (const [g, d] of Object.entries(b)) sum[g] = (sum[g] ?? 0n) + d;
  return sum;
}

/** How many distinct people there are: people whose names or aliases match (as names are compared) are one person. */
function distinctPeople(people: string[][]): number {
  const parent = people.map((_, i) => i);
  const find = (i: number): number => (parent[i] === i ? i : (parent[i] = find(parent[i])));
  const owner = new Map<string, number>();
  people.forEach((keys, i) => {
    for (const k of keys) {
      const j = owner.get(k);
      if (j === undefined) owner.set(k, i);
      else parent[find(i)] = find(j);
    }
  });
  return people.filter((_, i) => find(i) === i).length;
}

/** The figures of the sheet and all its descendants (the sheets naming it as their parent, and theirs), each sheet's
 *  own figures worked exactly as its header shows them, put together; undefined until every sheet of the tree has been
 *  read. `probes` must be rendered: it reads each sheet's figures. Loading the sheet re-reads its descendants, and their
 *  own data with them, so the figures are the store's (as of the screen's as-of date, when set). */
export function useTreeFigures(sheet: string): { sum: Figures | undefined; probes: ReactNode } {
  const qc = useQueryClient();
  const descendants = useDescendants(sheet);
  const [ready, setReady] = useState<string[] | undefined>(undefined);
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
    setFigures((prev) => (prev[s] === f || (prev[s] && f && sameFigures(prev[s]!, f)) ? prev : { ...prev, [s]: f }));
  }, []);
  const sheets = ready ? [sheet, ...ready] : undefined;
  const all = sheets?.map((s) => figures[s]);
  const done = all !== undefined && all.every((f) => f !== undefined);
  const zero: Figures = {
    people: [],
    due: [],
    overdue: [],
    settled: [],
    open: [],
    cut: [],
    overdueCount: 0,
    grades: {},
    statuses: Object.fromEntries(STATUSES.map((st) => [st, 0])) as Record<Status, number>,
  };
  const sum = done
    ? all!.reduce<Figures>(
        (a, f) => ({
          people: [...a.people, ...f!.people],
          due: [...a.due, ...f!.due],
          overdue: [...a.overdue, ...f!.overdue],
          settled: [...a.settled, ...f!.settled],
          open: [...a.open, ...f!.open],
          cut: [...a.cut, ...f!.cut],
          overdueCount: a.overdueCount + f!.overdueCount,
          grades: addGrades(a.grades, f!.grades),
          statuses: Object.fromEntries(STATUSES.map((st) => [st, a.statuses[st] + f!.statuses[st]])) as Record<Status, number>,
        }),
        zero,
      )
    : undefined;
  const probes = sheets?.map((s) => <SheetFigures key={s} sheet={s} report={report} />);
  return { sum, probes };
}

// Consolidated figures over the sheet and all its descendants (the sheets naming it as their parent, and theirs): the
// number of people, each counted once across the tree (people whose names or aliases match are one person), and the
// due-total, overdue-total, settled-total, open-total and cut total: every person's figure over all people of the tree added up, trimmed once of the single
// highest and single lowest when three or more have one. A sheet with no children shows its own figures. While the screen is set to an as-of date they are as of it: every sheet of the tree
// read as it stood at the end of that day, with that date as its today (each read carries the as-of date).
function Consolidated({ sheet }: { sheet: string }) {
  const fig = useFigures();
  const { sum, probes } = useTreeFigures(sheet);
  // the sheet's own grades, then any other grade a sheet under it has
  const own = useGrades(sheet);
  const grades = [...own, ...Object.keys(sum?.grades ?? {}).filter((g) => !own.includes(g))];
  return (
    <section data-testid="consolidated">
      {probes}
      Consolidated — People: <strong data-testid="consolidated-people-count">{sum ? distinctPeople(sum.people) : ''}</strong>
      {' · '}Due total: <strong data-testid="consolidated-due-total">{sum ? fig(format(trimmedSum(sum.due))) : ''}</strong>
      {' · '}Overdue total: <strong data-testid="consolidated-overdue-total">{sum ? fig(format(trimmedSum(sum.overdue))) : ''}</strong>
      {' · '}Settled total: <strong data-testid="consolidated-settled-total">{sum ? fig(format(trimmedSum(sum.settled))) : ''}</strong>
      {' · '}Open total: <strong data-testid="consolidated-open-total">{sum ? fig(format(trimmedSum(sum.open))) : ''}</strong>
      {' · '}Cut total: <strong data-testid="consolidated-cut-total">{sum ? fig(format(trimmedSum(sum.cut))) : ''}</strong>
      {grades.map((g) => (
        <span key={g}>
          {' · '}Grade {g} due: <strong data-testid={`consolidated-grade-${g}-due-total`}>{sum ? fig(format(sum.grades[g] ?? 0n)) : ''}</strong>
        </span>
      ))}
      {STATUSES.map((st) => (
        <span key={st}>
          {' · '}
          {st}: <strong data-testid={`consolidated-status-${st}-count`}>{sum ? sum.statuses[st] : ''}</strong>
        </span>
      ))}
    </section>
  );
}

export const contribution = HomePage.fill({ order: -99, Component: Consolidated });
