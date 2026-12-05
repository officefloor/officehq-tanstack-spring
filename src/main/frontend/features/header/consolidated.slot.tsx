import { useCallback, useEffect, useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { AppHeader } from '../../slots/defs/appHeader';
import { formatCents, useClaims } from '../claims/claimsQuery';
import { sheetOverdueFigures, useOverdueInputs } from '../claims/overdue.slot';
import { usePeople } from '../people/peopleQuery';
import { orderGrades, useGrades } from '../grades/gradesQuery';
import { gradeDueCents, STATUSES, statusCount } from '../summary/summary.slot';
import { sheetDueFigures, sheetSplitFigures } from '../rates/due.slot';
import { sheetCutFigures } from '../pools/cutTotal.slot';
import { usePools } from '../pools/poolsQuery';
import { trimmedSum } from '../rates/dueTotal';
import { useRates } from '../rates/ratesQuery';
import { useCurrentUser, useSheetId } from '../session/session';
import { useFloor, useLate } from '../settings/settingsQuery';
import { sheetKey, useSheet } from '../sheet/sheetQuery';

/** A sheet's figures: per person, the names they go by (name and aliases, as names are compared);
 *  each person's due-total (n/a skipped), overdue-total, settled-total, open-total and cut total in cents, untrimmed;
 *  per grade, the due-totals in cents of its people on that grade (retired left out); per status, its claims in it. */
type Figures = { people: string[][]; due: number[]; overdue: number[]; settled: number[]; open: number[]; cut: number[]; grades: Record<string, number>; statuses: Record<string, number> };

/** A key that is equal exactly when two figures are. */
function figuresKey(f: Figures): string {
  return [JSON.stringify(f.people), f.due.join(','), f.overdue.join(','),
    f.settled.join(','), f.open.join(','), f.cut.join(','),
    ...orderGrades(Object.keys(f.grades)).map((g) => `${g}=${f.grades[g] ?? 0}`), ...STATUSES.map((s) => f.statuses[s] ?? 0)].join(':');
}

/** The form in which names are compared: without surrounding spaces, ignoring case. */
const nameKey = (name: string) => name.trim().toLowerCase();

/** The number of distinct people over the tree: people whose names or aliases match are one person. */
function distinctPeople(people: string[][]): number {
  const parent = people.map((_, i) => i);
  const find = (i: number): number => (parent[i] === i ? i : (parent[i] = find(parent[i])));
  const byKey = new Map<string, number>();
  people.forEach((keys, i) => {
    for (const k of keys) {
      const j = byKey.get(k);
      if (j === undefined) byKey.set(k, i);
      else parent[find(i)] = find(j);
    }
  });
  return people.filter((_, i) => find(i) === i).length;
}

/** The ids of a sheet's descendants (the sheets naming it as their parent, their children, ...). */
function useDescendants(sheetId: string, user: string, enabled: boolean) {
  return useQuery({
    queryKey: [...sheetKey(sheetId), 'descendants'],
    queryFn: () => getJson<string[]>(`/api/sheets/${encodeURIComponent(sheetId)}/descendants`, user),
    enabled: enabled && sheetId !== '' && user !== '',
  });
}

/** Report a sheet's figures once known, and withdraw them when the sheet leaves the screen. */
function useReport(sheetId: string, figures: Figures | undefined, report: (id: string, f: Figures | undefined) => void) {
  const key = figures ? figuresKey(figures) : '';
  useEffect(() => {
    report(sheetId, figures);
    // figures is captured by its key
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [sheetId, key, report]);
  useEffect(() => () => report(sheetId, undefined), [sheetId, report]);
}

/** One sheet's figures, worked out by the same functions as its header counters; reported once known.
 *  While the screen shows an as-of date, every read carries it (api/http.ts), so these are the
 *  sheet's figures as it stood at the end of that date, with that date as its today. */
function SheetFigures({ sheetId, user, report }: { sheetId: string; user: string; report: (id: string, f: Figures | undefined) => void }) {
  const sheet = useSheet(sheetId, user);
  const people = usePeople(sheetId, user, sheet.isSuccess);
  const claims = useClaims(sheetId, user, sheet.isSuccess);
  const rates = useRates(sheetId, user, sheet.isSuccess);
  const floor = useFloor(sheetId, user, sheet.isSuccess);
  const late = useLate(sheetId, user, sheet.isSuccess);
  const overdueInputs = useOverdueInputs(sheetId, user, sheet.isSuccess);
  const grades = useGrades(sheetId, user);
  const pools = usePools(sheetId, user, sheet.isSuccess);
  const today = sheet.data?.today ?? '';

  let figures: Figures | undefined;
  if (people.data && claims.data && rates.data && grades.data && pools.data && today && floor && late && overdueInputs) {
    const split = sheetSplitFigures(people.data, claims.data, rates.data, today, floor, late);
    figures = {
      people: people.data.map((p) => [p.name, ...p.aliases].map(nameKey)),
      due: sheetDueFigures(people.data, claims.data, rates.data, today, floor, late),
      overdue: sheetOverdueFigures(people.data, overdueInputs.claims, overdueInputs.rates, overdueInputs.floor, overdueInputs.late),
      settled: split.settled,
      open: split.open,
      cut: sheetCutFigures(pools.data, people.data),
      grades: Object.fromEntries(grades.data.map(({ grade: g }) => [g, gradeDueCents(people.data!, claims.data!, rates.data!, today, floor, late, g)])),
      statuses: Object.fromEntries(STATUSES.map((s) => [s, statusCount(claims.data!, s)])),
    };
  }
  useReport(sheetId, figures, report);
  return null;
}

// Consolidated figures over the sheet and all its descendants: the number of people (people whose
// names or aliases match, as names are compared, counted once), and the due-total, overdue-total,
// settled-total, open-total and cut total of everyone in the tree added up, trimmed once over the whole tree (see trimmedSum); per grade, the due-totals of
// the people on it (retired left out) and per status, the claims in it, added up over the tree. A sheet with no children
// shows its own figures. While the screen shows an as-of date, they are every sheet of the tree as
// it stood at the end of that date.
function ConsolidatedFigures() {
  const [user] = useCurrentUser();
  const [sheetId] = useSheetId();
  const sheet = useSheet(sheetId, user);
  const descendants = useDescendants(sheetId, user, sheet.isSuccess);
  const [byId, setById] = useState<Record<string, Figures | undefined>>({});
  const report = useCallback((id: string, f: Figures | undefined) => {
    setById((prev) => (prev[id] === f || (prev[id] && f && figuresKey(prev[id]!) === figuresKey(f))
      ? prev : { ...prev, [id]: f }));
  }, []);

  if (!user || !sheet.data) return null;

  const ids = descendants.data ? [sheetId, ...descendants.data.filter((d) => d !== sheetId)] : [];
  const all = ids.length > 0 ? ids.map((id) => byId[id]) : [];
  const ready = all.length > 0 && all.every((f) => f !== undefined);
  const sum = (pick: (f: Figures) => number) => all.reduce((a, f) => a + pick(f!), 0);
  const flat = <T,>(pick: (f: Figures) => T[]) => all.flatMap((f) => pick(f!));

  return (
    <section data-testid="consolidated-figures">
      {ids.map((id) => (
        <SheetFigures key={id} sheetId={id} user={user} report={report} />
      ))}
      Consolidated — people: <strong data-testid="consolidated-people-count">{ready ? String(distinctPeople(flat((f) => f.people))) : ''}</strong>{' '}
      due total: <strong data-testid="consolidated-due-total">{ready ? formatCents(trimmedSum(flat((f) => f.due))) : ''}</strong>{' '}
      overdue total: <strong data-testid="consolidated-overdue-total">{ready ? formatCents(trimmedSum(flat((f) => f.overdue))) : ''}</strong>{' '}
      settled total: <strong data-testid="consolidated-settled-total">{ready ? formatCents(trimmedSum(flat((f) => f.settled))) : ''}</strong>{' '}
      open total: <strong data-testid="consolidated-open-total">{ready ? formatCents(trimmedSum(flat((f) => f.open))) : ''}</strong>{' '}
      cut total: <strong data-testid="consolidated-cut-total">{ready ? formatCents(trimmedSum(flat((f) => f.cut))) : ''}</strong>
      <table>
        <thead>
          <tr><th>Grade</th><th>Due total</th></tr>
        </thead>
        <tbody>
          {orderGrades(ready ? flat((f) => Object.keys(f.grades)) : []).map((g) => (
            <tr key={g} data-testid={`consolidated-grade-${g}`}>
              <td>{g}</td>
              <td data-testid={`consolidated-grade-${g}-due-total`}>{ready ? formatCents(sum((f) => f.grades[g] ?? 0)) : ''}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <table>
        <thead>
          <tr><th>Status</th><th>Claims</th></tr>
        </thead>
        <tbody>
          {STATUSES.map((s) => (
            <tr key={s} data-testid={`consolidated-status-${s}`}>
              <td>{s}</td>
              <td data-testid={`consolidated-status-${s}-count`}>{ready ? String(sum((f) => f.statuses[s] ?? 0)) : ''}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

export const contribution = AppHeader.fill({ order: 25, Component: ConsolidatedFigures });
