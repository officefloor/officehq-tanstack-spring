import { useQuery } from '@tanstack/react-query';
import { useCallback, useEffect, useState } from 'react';
import { useAsOf } from '../../api/asOf';
import { getCurrentJson, getJson } from '../../api/http';
import { SheetView } from '../../slots/defs/sheetView';
import { useOverdue } from '../overdue/overdue.slot';
import { usePeople, type Person } from '../people/usePeople';
import { useDueTotals, useSplitTotals } from '../rates/rates.slot';
import { useCutTotals } from '../pools/cutTotals.slot';
import { STATUSES, useStatusCounts } from '../summary/summary.slot';
import { hundredths, money, trimmedSum } from '../rates/useRates';
import { Fig } from '../locale/Fig';
import { useGradeCodes } from '../grades/useGrades';

/** A sheet's own figures, as its header shows them; null until its people have been read. */
type Figures = {
  /** per person on the sheet, their name and aliases as names are compared */
  people: string[][];
  /** every person's due-total (n/a ones left out) */
  due: bigint[];
  /** every person's overdue-total */
  overdue: bigint[];
  /** every person's settled-total */
  settled: bigint[];
  /** every person's open-total */
  open: bigint[];
  /** every person's cut total */
  cut: bigint[];
  /** per grade, the due-totals of the people on it (retired people left out) added up */
  grades: Record<string, bigint>;
  /** per status, how many of the sheet's claims have it */
  statuses: Record<string, number>;
} | null;

/** The sheet's descendants (children, their children, ...), under ['sheet', id, 'descendants']. */
export function useDescendants(sheetId: string) {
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
      getJson<{
        dueTotal: string;
        overdueTotal: string;
        dueFigures: string[];
        overdueFigures: string[];
        settledFigures: string[];
        openFigures: string[];
        cutFigures: string[];
      }>(
        `/api/sheets/${encodeURIComponent(sheetId)}/totals`,
      ),
    enabled: asOf !== '',
  });
}

/** A name as compared: without surrounding spaces, without regard to case. */
const nameKey = (name: string) => name.trim().toLowerCase();

/**
 * Works out one sheet's figures — the people on it (by name and aliases), and each person's
 * due-total and overdue-total as that sheet shows them — and reports them. Shows nothing. With no as-of date they are of the sheet
 * as it is now; with one, of the sheet as it stood at the end of that day, with that date as its
 * today.
 */
function SheetFigures({ sheetId, report }: { sheetId: string; report: (id: string, f: Figures) => void }) {
  const asOf = useAsOf();
  const people = useTreePeople(sheetId, asOf);
  // while the screen shows an as-of date every sheet's figures come from the server as of that
  // date (nothing can change meanwhile); otherwise they are the live ones
  const dated = useAsOfTotals(sheetId, asOf).data;
  const listed = usePeople(sheetId).data ?? [];
  const GRADES = useGradeCodes(sheetId);
  const dueOfPerson = useDueTotals(sheetId);
  const overdueOf = useOverdue(sheetId);
  const liveDue = listed.map((p) => dueOfPerson(p.id)).filter((d): d is bigint => d !== null);
  const liveOverdue = listed.map((p) => overdueOf(p.id).total);
  const due = asOf !== '' ? (dated ? dated.dueFigures.map(hundredths) : undefined) : liveDue;
  const overdue = asOf !== '' ? (dated ? dated.overdueFigures.map(hundredths) : undefined) : liveOverdue;
  const splitOf = useSplitTotals(sheetId);
  const cutOf = useCutTotals(sheetId);
  const liveSplit = listed.map((p) => splitOf(p.id));
  const settled = asOf !== '' ? dated?.settledFigures.map(hundredths) : liveSplit.map((t) => t.settled);
  const open = asOf !== '' ? dated?.openFigures.map(hundredths) : liveSplit.map((t) => t.open);
  const cut = asOf !== '' ? dated?.cutFigures.map(hundredths) : listed.map((p) => cutOf(p.id));
  const dueKey = due?.join(',');
  const overdueKey = overdue?.join(',');
  const settledKey = settled?.join(',');
  const openKey = open?.join(',');
  const cutKey = cut?.join(',');
  const peopleKey = people.data
    ? JSON.stringify(people.data.map((p) => [p.name, ...(p.aliases ?? [])].map(nameKey)))
    : undefined;
  // per grade and per status, as the sheet's summary works them out
  const countOf = useStatusCounts(sheetId);
  const active = listed.filter((p) => !p.retired);
  const gradeKey = GRADES.map((g) =>
    `${g}:${active.filter((p) => p.grade === g).reduce((sum, p) => sum + (dueOfPerson(p.id) ?? 0n), 0n).toString()}`,
  ).join(',');
  const statusKey = STATUSES.map((s) => countOf(s)).join(',');
  useEffect(() => {
    const gradeDues = gradeKey.split(',').map((e) => e.split(':') as [string, string]);
    const statusCounts = statusKey.split(',');
    report(
      sheetId,
      peopleKey === undefined ||
        dueKey === undefined ||
        overdueKey === undefined ||
        settledKey === undefined ||
        openKey === undefined ||
        cutKey === undefined
        ? null
        : {
            people: JSON.parse(peopleKey) as string[][],
            due: dueKey === '' ? [] : dueKey.split(',').map(BigInt),
            overdue: overdueKey === '' ? [] : overdueKey.split(',').map(BigInt),
            settled: settledKey === '' ? [] : settledKey.split(',').map(BigInt),
            open: openKey === '' ? [] : openKey.split(',').map(BigInt),
            cut: cutKey === '' ? [] : cutKey.split(',').map(BigInt),
            grades: Object.fromEntries(gradeDues.map(([g, due]) => [g, BigInt(due)])),
            statuses: Object.fromEntries(STATUSES.map((s, i) => [s, Number(statusCounts[i])])),
          },
    );
  }, [report, sheetId, peopleKey, dueKey, overdueKey, settledKey, openKey, cutKey, gradeKey, statusKey]);
  return null;
}

/**
 * How many people there are over the tree, each counted once: people whose names or aliases match
 * (as names are compared), directly or through others, are one person.
 */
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

/**
 * The consolidated figures over the sheet and all its descendants: the number of people, each
 * counted once across the tree (see {@link distinctPeople}); the due-total, overdue-total,
 * settled-total, open-total and cut total,
 * every person's figure over the tree (each as their sheet shows it) added up once, leaving out the
 * single highest and the single lowest when three or more people have one — while an as-of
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
  // every grade of the sheet, then any other a sheet below it has, in the order first met
  const grades = [...new Set([...useGradeCodes(sheetId), ...all.flatMap((f) => (f ? Object.keys(f.grades) : []))])];
  const ready = all.every((f) => f !== null);
  const flat = (pick: (f: NonNullable<Figures>) => bigint[]) => all.flatMap((f) => (f ? pick(f) : []));
  const sum = (pick: (f: NonNullable<Figures>) => bigint) =>
    all.reduce((s, f) => s + (f ? pick(f) : 0n), 0n);
  return (
    <section data-testid="consolidated">
      {sheets.map((id) => (
        <SheetFigures key={id} sheetId={id} report={report} />
      ))}
      <p>
        Consolidated ({sheets.length} sheet{sheets.length === 1 ? '' : 's'}): people{' '}
        <strong data-testid="consolidated-people-count">{ready ? distinctPeople(all.flatMap((f) => (f ? f.people : []))).toString() : ''}</strong>, due
        total <strong data-testid="consolidated-due-total"><Fig v={ready ? money(trimmedSum(flat((f) => f.due))) : ''} /></strong>, overdue
        total <strong data-testid="consolidated-overdue-total"><Fig v={ready ? money(trimmedSum(flat((f) => f.overdue))) : ''} /></strong>, settled
        total <strong data-testid="consolidated-settled-total"><Fig v={ready ? money(trimmedSum(flat((f) => f.settled))) : ''} /></strong>, open
        total <strong data-testid="consolidated-open-total"><Fig v={ready ? money(trimmedSum(flat((f) => f.open))) : ''} /></strong>, cut
        total <strong data-testid="consolidated-cut-total"><Fig v={ready ? money(trimmedSum(flat((f) => f.cut))) : ''} /></strong>
      </p>
      <table>
        <thead>
          <tr>
            <th>Grade</th>
            <th>Due total</th>
          </tr>
        </thead>
        <tbody>
          {grades.map((g) => (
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
