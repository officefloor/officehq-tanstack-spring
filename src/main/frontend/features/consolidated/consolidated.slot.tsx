import { useQuery } from '@tanstack/react-query';
import { useCallback, useEffect, useState } from 'react';
import { useAsOf } from '../../api/asOf';
import { getCurrentJson, getJson } from '../../api/http';
import { SheetView } from '../../slots/defs/sheetView';
import { useSheetOverdue } from '../overdue/overdue.slot';
import { GRADES, usePeople, type Person } from '../people/usePeople';
import { useDueTotals, useSheetDueTotal } from '../rates/rates.slot';
import { STATUSES, useStatusCounts } from '../summary/summary.slot';
import { hundredths, money } from '../rates/useRates';
import { Fig } from '../locale/Fig';

/** A sheet's own figures, as its header shows them; null until its people have been read. */
type Figures = {
  people: number;
  due: bigint;
  overdue: bigint;
  /** per grade, the due-totals of the people on it (retired people left out) added up */
  grades: Record<string, bigint>;
  /** per status, how many of the sheet's claims have it */
  statuses: Record<string, number>;
} | null;

/** The sheet's descendants (children, their children, ...), under ['sheet', id, 'descendants']. */
function useDescendants(sheetId: string) {
  return useQuery({
    queryKey: ['sheet', sheetId, 'descendants'],
    queryFn: () => getJson<string[]>(`/api/sheets/${encodeURIComponent(sheetId)}/descendants`),
  });
}

/** The people on the sheet as it is now, under ['sheet', id, 'people', 'current']; or, while the
 *  screen shows an as-of date, as the sheet stood at the end of that day, under
 *  ['sheet', id, 'people', 'as-of', date]. */
function useTreePeople(sheetId: string, asOf: string) {
  return useQuery({
    queryKey: asOf === '' ? ['sheet', sheetId, 'people', 'current'] : ['sheet', sheetId, 'people', 'as-of', asOf],
    queryFn: () =>
      asOf === ''
        ? getCurrentJson<Person[]>(`/api/sheets/${encodeURIComponent(sheetId)}/people`)
        : getJson<Person[]>(`/api/sheets/${encodeURIComponent(sheetId)}/people`),
  });
}

/** The sheet's totals as the server works them out for the sheet as it stood at the end of the
 *  as-of date, with that date as its today, under ['sheet', id, 'totals', 'as-of', date]; read
 *  only while the screen shows an as-of date. */
function useAsOfTotals(sheetId: string, asOf: string) {
  return useQuery({
    queryKey: ['sheet', sheetId, 'totals', 'as-of', asOf],
    queryFn: () =>
      getJson<{ dueTotal: string; overdueTotal: string }>(`/api/sheets/${encodeURIComponent(sheetId)}/totals`),
    enabled: asOf !== '',
  });
}

/**
 * Works out one sheet's figures — the people on it, its due-total and its overdue-total, each as
 * that sheet shows them — and reports them. Shows nothing. With no as-of date they are of the sheet
 * as it is now; with one, of the sheet as it stood at the end of that day, with that date as its
 * today.
 */
function SheetFigures({ sheetId, report }: { sheetId: string; report: (id: string, f: Figures) => void }) {
  const asOf = useAsOf();
  const people = useTreePeople(sheetId, asOf);
  // while the screen shows an as-of date every sheet's figures come from the server as of that
  // date (nothing can change meanwhile); otherwise they are the live ones
  const dated = useAsOfTotals(sheetId, asOf).data;
  const liveDue = useSheetDueTotal(sheetId);
  const liveOverdue = useSheetOverdue(sheetId).total;
  const due = asOf !== '' ? (dated ? hundredths(dated.dueTotal) : undefined) : liveDue;
  const overdue = asOf !== '' ? (dated ? hundredths(dated.overdueTotal) : undefined) : liveOverdue;
  const count = people.data?.length;
  // per grade and per status, as the sheet's summary works them out
  const listed = usePeople(sheetId).data ?? [];
  const dueOfPerson = useDueTotals(sheetId);
  const countOf = useStatusCounts(sheetId);
  const active = listed.filter((p) => !p.retired);
  const gradeKey = GRADES.map((g) =>
    active.filter((p) => p.grade === g).reduce((sum, p) => sum + (dueOfPerson(p.id) ?? 0n), 0n).toString(),
  ).join(',');
  const statusKey = STATUSES.map((s) => countOf(s)).join(',');
  useEffect(() => {
    const gradeDues = gradeKey.split(',');
    const statusCounts = statusKey.split(',');
    report(
      sheetId,
      count === undefined || due === undefined || overdue === undefined
        ? null
        : {
            people: count,
            due,
            overdue,
            grades: Object.fromEntries(GRADES.map((g, i) => [g, BigInt(gradeDues[i])])),
            statuses: Object.fromEntries(STATUSES.map((s, i) => [s, Number(statusCounts[i])])),
          },
    );
  }, [report, sheetId, count, due, overdue, gradeKey, statusKey]);
  return null;
}

/**
 * The consolidated figures over the sheet and all its descendants: the number of people, and the
 * due-total and overdue-total of each sheet as that sheet shows them, added up — while an as-of
 * date is shown, every sheet as it stood at the end of that day; per grade, the due-totals of the
 * people on it (retired people left out) added up over the tree; and per status, how many claims
 * over the tree have it. A sheet with no children shows its own figures.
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
      <table>
        <thead>
          <tr>
            <th>Grade</th>
            <th>Due total</th>
          </tr>
        </thead>
        <tbody>
          {GRADES.map((g) => (
            <tr key={g}>
              <td>{g}</td>
              <td data-testid={`consolidated-grade-${g}-due-total`}>
                <Fig v={ready ? money(sum((f) => f.grades[g] ?? 0n)) : ''} />
              </td>
            </tr>
          ))}
        </tbody>
      </table>
      <table>
        <thead>
          <tr>
            <th>Status</th>
            <th>Claims</th>
          </tr>
        </thead>
        <tbody>
          {STATUSES.map((s) => (
            <tr key={s}>
              <td>{s}</td>
              <td data-testid={`consolidated-status-${s}-count`}>
                {ready ? sum((f) => BigInt(f.statuses[s] ?? 0)).toString() : ''}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

export const contribution = SheetView.fill({ order: -90, Component: Consolidated });
