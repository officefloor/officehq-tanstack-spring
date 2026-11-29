import { useQueryClient } from '@tanstack/react-query';
import { useCallback, useEffect, useState } from 'react';
import { HomePage } from '../../slots/defs/homePage';
import { useSheetFigures } from '../header/header.slot';
import { format } from '../rates/rates';
import { useDescendants } from './consolidated';
import { useFigures } from '../locale/locale';
import { GRADES, type Grade } from '../people/people';
import { STATUSES } from '../summary/summary.slot';

type Status = (typeof STATUSES)[number];
type Figures = { people: number; due: bigint; overdue: bigint; grades: Record<Grade, bigint>; statuses: Record<Status, number> };

const sameFigures = (a: Figures, b: Figures) =>
  a.people === b.people &&
  a.due === b.due &&
  a.overdue === b.overdue &&
  GRADES.every((g) => a.grades[g] === b.grades[g]) &&
  STATUSES.every((st) => a.statuses[st] === b.statuses[st]);

// One sheet's own figures, worked exactly as that sheet's header shows them, handed up once read.
function SheetFigures({ sheet, report }: { sheet: string; report: (sheet: string, f: Figures | undefined) => void }) {
  const { people, due, overdue, gradeDue, statusCount, loaded } = useSheetFigures(sheet);
  const count = people.length;
  const gradeKey = GRADES.map((g) => String(gradeDue[g])).join(',');
  const statusKey = STATUSES.map((st) => statusCount[st]).join(',');
  useEffect(() => {
    report(sheet, loaded ? { people: count, due, overdue: overdue.total, grades: gradeDue, statuses: statusCount } : undefined);
    // gradeDue/statusCount are fresh objects each render; their keys stand in for them.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [sheet, report, loaded, count, due, overdue.total, gradeKey, statusKey]);
  useEffect(() => () => report(sheet, undefined), [sheet, report]);
  return null;
}

// Consolidated figures over the sheet and all its descendants (the sheets naming it as their parent, and theirs): the
// number of people, and each sheet's due-total and overdue-total as that sheet shows them, added up. A sheet with no
// children shows its own figures. While the screen is set to an as-of date they are as of it: every sheet of the tree
// read as it stood at the end of that day, with that date as its today (each read carries the as-of date).
function Consolidated({ sheet }: { sheet: string }) {
  const fig = useFigures();
  const qc = useQueryClient();
  const descendants = useDescendants(sheet);
  const [ready, setReady] = useState<string[] | undefined>(undefined);
  // Loading the sheet re-reads its descendants; their own data is re-read with them, so the figures are the store's
  // (as of the screen's as-of date, when set).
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
    people: 0,
    due: 0n,
    overdue: 0n,
    grades: Object.fromEntries(GRADES.map((g) => [g, 0n])) as Record<Grade, bigint>,
    statuses: Object.fromEntries(STATUSES.map((st) => [st, 0])) as Record<Status, number>,
  };
  const sum = done
    ? all!.reduce<Figures>(
        (a, f) => ({
          people: a.people + f!.people,
          due: a.due + f!.due,
          overdue: a.overdue + f!.overdue,
          grades: Object.fromEntries(GRADES.map((g) => [g, a.grades[g] + f!.grades[g]])) as Record<Grade, bigint>,
          statuses: Object.fromEntries(STATUSES.map((st) => [st, a.statuses[st] + f!.statuses[st]])) as Record<Status, number>,
        }),
        zero,
      )
    : undefined;
  return (
    <section data-testid="consolidated">
      {sheets?.map((s) => <SheetFigures key={s} sheet={s} report={report} />)}
      Consolidated — People: <strong data-testid="consolidated-people-count">{sum ? sum.people : ''}</strong>
      {' · '}Due total: <strong data-testid="consolidated-due-total">{sum ? fig(format(sum.due)) : ''}</strong>
      {' · '}Overdue total: <strong data-testid="consolidated-overdue-total">{sum ? fig(format(sum.overdue)) : ''}</strong>
      {GRADES.map((g) => (
        <span key={g}>
          {' · '}Grade {g} due: <strong data-testid={`consolidated-grade-${g}-due-total`}>{sum ? fig(format(sum.grades[g])) : ''}</strong>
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
