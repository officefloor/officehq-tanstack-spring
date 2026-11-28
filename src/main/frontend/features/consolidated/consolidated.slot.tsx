import { useQuery } from '@tanstack/react-query';
import { HomeMain } from '../../slots/defs/homeMain';
import { getJson, getJsonLive } from '../../api/http';
import { asString, useSearchParam } from '../../url/useSearchParam';
import { useCurrentSheet, useCurrentUser } from '../session/session';
import { gradeOn, nameKey, useGrades, usePeople } from '../people/people';
import { useClaims } from '../claims/claims';
import { STATUSES } from '../summary/summary.slot';
import type { Person } from '../people/people';
import type { Claim } from '../claims/claims';
import { ratesOn, sumKnown, trimmedSum, useRateByGrade, useRates } from '../rates/rates';
import type { Rate } from '../rates/rates';
import { personDueTotal } from '../rates/rates.slot';
import { personOverdue } from '../overdue/overdue';
import { lateOf, useSheetFloor, useSheetLate, useSheetTerms } from '../sheet/sheet';
import type { Late, SheetInfo } from '../sheet/sheet';
import { useFig } from '../locale/locale';
import { personSplit } from '../settledOpen/settledOpen.slot';
import { personCutTotal } from '../pools/cutTotals.slot';
import { usePools } from '../pools/pools';
import type { PoolRow } from '../pools/pools';

// Consolidated figures: over the sheet and all its descendants (a sheet's children are the sheets
// naming it as their parent). The number of people counts each person once across the tree: people
// whose names or aliases match (as names are compared) are one person. The due-total and
// overdue-total take every person's figure over the tree, each as their own sheet shows it (with its
// own today, settings and rates), and trim once over the whole tree: added up, less the single
// highest and the single lowest figure when three or more people have one. A sheet with no children
// shows its own figures. While this screen is shown as of a date, they are the figures as
// of that date too: every sheet of the tree as it stood at the end of that day (the server answers
// each read so), with that date as the sheet's today.
// The settled-total, open-total and cut total likewise take every person's figure over the tree and
// trim once over it.
// Per grade, the due-totals of the people on that grade (on each sheet's today; retired people left
// out), as each sheet's summary shows them, added up over the tree; per status, the number of claims
// in that status over the tree.

type Figures = {
  /** Each person's names (their name and aliases), as names are compared. */
  people: string[][];
  /** Each person's due-total and overdue-total, as their sheet shows them. */
  due: string[];
  overdue: string[];
  /** Each person's settled-total, open-total and cut total, as their sheet shows them. */
  settled: string[];
  open: string[];
  cut: string[];
  /** Each grade's due-total, by grade (a grade no one on the sheet is on is left out: none due). */
  grades: Map<string, string>;
  statuses: number[];
};

/** Each person's name and aliases as names are compared. */
const namesOf = (people: Person[]) => people.map((p) => [p.name, ...(p.aliases ?? [])].map(nameKey));

/** How many distinct people: those sharing a name or alias (directly or through others) are one. */
function distinctPeople(people: string[][]): number {
  const parent = people.map((_, i) => i);
  const find = (i: number): number => (parent[i] === i ? i : (parent[i] = find(parent[i])));
  const owner = new Map<string, number>();
  people.forEach((names, i) => names.forEach((n) => {
    const j = owner.get(n);
    if (j === undefined) owner.set(n, i);
    else parent[find(i)] = find(j);
  }));
  return people.filter((_, i) => find(i) === i).length;
}

/** One sheet's per-grade due-totals (by grade) and per-status claim counts (in STATUSES order). */
function breakdownOf(people: Person[], claims: Claim[], rates: Rate[], byGrade: Map<string, string>, floor: string, late: Late) {
  const active = people.filter((p) => !p.retired);
  const grades = new Map<string, string>();
  const onGrade = new Map<string, string[]>();
  for (const p of active) {
    const g = gradeOn(p, late.today);
    if (!g) continue;
    onGrade.set(g, [...(onGrade.get(g) ?? []), personDueTotal(p, claims, rates, byGrade, floor, late)]);
  }
  onGrade.forEach((dues, g) => grades.set(g, sumKnown(dues)));
  const statuses = STATUSES.map((st) => claims.filter((c) => c.status === st).length);
  return { grades, statuses };
}

const sheetPath = (id: string) => `/api/sheets/${encodeURIComponent(id)}`;

/**
 * One sheet's own figures — now, or as of this screen's as-of date when `asOf` is set — read and
 * computed exactly as that sheet's screen computes them.
 */
async function figuresOf(id: string, asOf: boolean): Promise<Figures> {
  const get = asOf ? getJson : getJsonLive;
  const [info, people, claims, rates, pools] = await Promise.all([
    get<SheetInfo>(sheetPath(id)),
    get<Person[]>(`${sheetPath(id)}/people`),
    get<Claim[]>(`${sheetPath(id)}/claims`),
    get<Rate[]>(`${sheetPath(id)}/rates`),
    get<PoolRow[]>(`${sheetPath(id)}/pools`),
  ]);
  const late = lateOf(info);
  const byGrade = ratesOn(rates, info.today);
  return ownFigures(people, claims, rates, pools, byGrade, info.floor, info.terms, late);
}

/** Each person's settled-total and open-total on one sheet. */
function splitsOf(people: Person[], claims: Claim[], rates: Rate[], byGrade: Map<string, string>, floor: string, late: Late) {
  const each = people.map((p) => personSplit(p, claims, rates, byGrade, floor, late));
  return { settled: each.map((s) => s.settled), open: each.map((s) => s.open) };
}

/** One sheet's figures from its data as read. */
function ownFigures(people: Person[], claims: Claim[], rates: Rate[], pools: PoolRow[], byGrade: Map<string, string>, floor: string, terms: number, late: Late): Figures {
  return {
    people: namesOf(people),
    due: people.map((p) => personDueTotal(p, claims, rates, byGrade, floor, late)),
    overdue: people.map((p) => personOverdue(p, claims, rates, floor, terms, late.today, late).total),
    ...splitsOf(people, claims, rates, byGrade, floor, late),
    cut: people.map((p) => personCutTotal(p.id, pools)),
    ...breakdownOf(people, claims, rates, byGrade, floor, late),
  };
}

/**
 * The descendants' figures — and, while this screen is shown as of a date, the sheet's own too
 * (first), all as of that date — kept under the sheet's key so re-loading the sheet re-reads them.
 */
function useLiveFigures(asOf: string) {
  const [sheet] = useCurrentSheet();
  return useQuery({
    queryKey: ['sheet', sheet, 'consolidated', asOf] as const,
    queryFn: async () => {
      const ids = await getJsonLive<string[]>(`${sheetPath(sheet)}/descendants`);
      const dated = asOf !== '';
      return Promise.all((dated ? [sheet, ...ids] : ids).map((id) => figuresOf(id, dated)));
    },
    enabled: sheet !== '',
  });
}

function Consolidated() {
  const fig = useFig();
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const [asOf] = useSearchParam('asof', asString);
  const people = usePeople();
  const terms = useSheetTerms();
  const claims = useClaims();
  const rates = useRates();
  const byGrade = useRateByGrade();
  const floor = useSheetFloor();
  const late = useSheetLate();
  const live = useLiveFigures(asOf);
  const gradeList = useGrades();
  const pools = usePools();
  if (!user || !sheet) return null;
  // shown as of a date: the sheet's own figures are read as of it, with the descendants'
  const ready = live.isSuccess && (asOf !== '' || (people.isSuccess && claims.isSuccess && rates.isSuccess
    && pools.isSuccess && floor !== '' && late !== undefined && terms !== undefined));
  const all: Figures[] = !ready ? [] : asOf !== '' ? live.data
    : [ownFigures(people.data!, claims.data!, rates.data!, pools.data!, byGrade, floor, terms!, late!), ...live.data];
  return (
    <section data-testid="consolidated">
      Consolidated: people{' '}
      <strong data-testid="consolidated-people-count">{ready ? String(distinctPeople(all.flatMap((f) => f.people))) : ''}</strong>
      {', '}due <strong data-testid="consolidated-due-total">{fig(ready ? trimmedSum(all.flatMap((f) => f.due)) : '')}</strong>
      {', '}overdue{' '}
      <strong data-testid="consolidated-overdue-total">{fig(ready ? trimmedSum(all.flatMap((f) => f.overdue)) : '')}</strong>
      {', '}settled{' '}
      <strong data-testid="consolidated-settled-total">{fig(ready ? trimmedSum(all.flatMap((f) => f.settled)) : '')}</strong>
      {', '}open{' '}
      <strong data-testid="consolidated-open-total">{fig(ready ? trimmedSum(all.flatMap((f) => f.open)) : '')}</strong>
      {', '}cut{' '}
      <strong data-testid="consolidated-cut-total">{fig(ready ? trimmedSum(all.flatMap((f) => f.cut)) : '')}</strong>
      {gradeList.map((g) => (
        <span key={g}>
          {', '}grade {g} due{' '}
          <strong data-testid={`consolidated-grade-${g}-due-total`}>{fig(ready ? sumKnown(all.flatMap((f) => f.grades.get(g) ?? [])) : '')}</strong>
        </span>
      ))}
      {STATUSES.map((st, i) => (
        <span key={st}>
          {', '}{st}{' '}
          <strong data-testid={`consolidated-status-${st}-count`}>{ready ? String(all.reduce((n, f) => n + f.statuses[i], 0)) : ''}</strong>
        </span>
      ))}
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 31, Component: Consolidated });
