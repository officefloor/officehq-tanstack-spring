import { HomePage } from '../../slots/defs/homePage';
import { reviewsAssignedTo, useClaims } from '../claims/claims';
import { sheetOverdue } from '../overdue/overdue';
import { gradeOn, useGradeRows, isRetired, usePeople, type Grade, type Person } from '../people/people';
import { NA, format, useRates } from '../rates/rates';
import { personDue, sheetDue, usePersonDues, useDueCap } from '../rates/due.slot';
import { crewDue, useCrews } from '../crews/crews';
import { personOverdue } from '../overdue/overdue';
import { useSession } from '../session/session';
import { useFloor, useLate, useSettings, useTerms } from '../settings/settings';
import { useSheetToday } from '../sheet/today';
import { STATUSES } from '../summary/summary.slot';
import { useFigures } from '../locale/locale';
import { splitFigures } from '../rates/split.slot';
import { cutFigures } from '../pools/cuts.slot';
import { usePools } from '../pools/pools';

/** A sheet's own figures as its header shows them: how many people are on it (retired ones included), its due-total and
 *  its overdue-total (in hundredths); `loaded` once everything they are worked from has been read. */
export function useSheetFigures(sheet: string) {
  const peopleQ = usePeople(sheet);
  const claimsQ = useClaims(sheet);
  const ratesQ = useRates(sheet);
  const settingsQ = useSettings(sheet);
  const gradesQ = useGradeRows(sheet);
  const people = peopleQ.data ?? [];
  const claims = claimsQ.data ?? [];
  const rates = ratesQ.data;
  const today = useSheetToday(sheet);
  const floor = useFloor(sheet);
  const late = useLate(sheet);
  const cap = useDueCap(sheet);
  const terms = useTerms(sheet);
  const due = sheetDue(people, claims, rates, today, floor, late, cap, people);
  const overdue = sheetOverdue(people, claims, rates, floor, terms, today, late.pct, late.policyDate, late.grace, late.rounding);
  const user = useSession().data?.user ?? null;
  const me = user === null ? undefined : findByNameOrAlias(people, user);
  const myDue = me && personDue(me, claims, rates, today, floor, late, cap, people);
  const myOverdue = me && personOverdue(me, claims, rates, floor, terms, today, late.pct, late.policyDate, late.grace, late.rounding).total;
  const crewsQ = useCrews(sheet);
  const dues = usePersonDues(sheet);
  // The due-totals of the crews `me` leads, added up; undefined when they lead none.
  const myCrews = me ? (crewsQ.data ?? []).filter((c) => c.lead?.id === me.id) : [];
  const myCrewDue = myCrews.length === 0 ? undefined : myCrews.reduce<bigint>((s, c) => s + crewDue(c, dues), 0n);
  // The due-totals of the people the signed-in user watches, as their person rows show them, added up (0 when none).
  const watchedDue = people
    .filter((p) => p.watched)
    .reduce<bigint>((s, p) => s + (personDue(p, claims, rates, today, floor, late, cap, people) ?? 0n), 0n);
  // Per grade of the sheet, the due-totals of the unretired people on it on the sheet's today added up, as the summary shows them.
  const unretired = people.filter((p) => !isRetired(p));
  const gradeDue = Object.fromEntries(
    (gradesQ.data ?? []).map(({ grade: g }) => [
      g,
      unretired
        .filter((p) => (today === undefined ? p.grade : gradeOn(p, today)) === g)
        .reduce<bigint>((s, p) => s + (personDue(p, claims, rates, today, floor, late, cap, people) ?? 0n), 0n),
    ]),
  ) as Record<Grade, bigint>;
  // Per status, how many claims have it.
  const statusCount = Object.fromEntries(STATUSES.map((st) => [st, claims.filter((c) => c.status === st).length])) as Record<
    (typeof STATUSES)[number],
    number
  >;
  // Each person's own due-total (skipping those that are n/a) and overdue-total, untrimmed, and the names they go by
  // (name and aliases, as names are compared), so a tree of sheets can trim and count over all its people at once.
  const dueFigures = people.map((p) => personDue(p, claims, rates, today, floor, late, cap, people)).filter((d): d is bigint => d !== undefined);
  const overdueFigures = people.map(
    (p) => personOverdue(p, claims, rates, floor, terms, today, late.pct, late.policyDate, late.grace, late.rounding).total,
  );
  // Each person's settled-total, open-total and cut total, untrimmed, likewise.
  const split = splitFigures(people, claims, rates, floor, late);
  const settledFigures = split.settled;
  const openFigures = split.open;
  const poolsQ = usePools(sheet);
  const cuts = cutFigures(poolsQ.data ?? [], people);
  const nameKeys = people.map((p) => [p.name, ...(p.aliases ?? [])].map(nameKey).filter((k) => k !== ''));
  const loaded = !!peopleQ.data && !!gradesQ.data && !!claimsQ.data && !!rates && !!settingsQ.data && today !== undefined
    && !!poolsQ.data;
  return { people, claims, due, dueFigures, overdueFigures, settledFigures, openFigures, cutFigures: cuts, nameKeys, gradeDue, statusCount, overdue, me, myDue, myOverdue, myCrewDue, watchedDue, loaded };
}

/** A name as names are compared: trimmed and ignoring case. */
export const nameKey = (name: string): string => name.trim().toLowerCase();

/** The person on the sheet with this name or alias, as names are compared: trimmed and ignoring case. */
function findByNameOrAlias(people: Person[], name: string): Person | undefined {
  const key = name.trim().toLowerCase();
  if (key === '') return undefined;
  const is = (n: string) => n.trim().toLowerCase() === key;
  return people.find((p) => is(p.name)) ?? people.find((p) => (p.aliases ?? []).some(is));
}

// The sheet's header, shown at the top at all times: how many people are on the sheet (retired ones included), how
// many claims are in each status, the sheet's due-total and overdue-total — each worked by the same function as the
// figure it repeats (the summary's status counts, the rollup totals) — and the signed-in user's own due-total and
// overdue-total, as their person row shows them, when a person on the sheet has their name or alias (blank otherwise),
// and, when that person leads a crew, the due-totals of the crews they lead added up (blank otherwise), and how many
// REVIEW claims are assigned to the signed-in user, and the due-totals of the people they watch added up.
function Header({ sheet }: { sheet: string }) {
  const fig = useFigures();
  const { people, claims, due, overdue, me, myDue, myOverdue, myCrewDue, watchedDue } = useSheetFigures(sheet);
  const user = useSession().data?.user ?? null;
  return (
    <header data-testid="header">
      People: <strong data-testid="header-people-count">{people.length}</strong>
      {STATUSES.map((s) => (
        <span key={s}>
          {' · '}
          {s}: <strong data-testid={`header-claims-${s}-count`}>{claims.filter((c) => c.status === s).length}</strong>
        </span>
      ))}
      {' · '}Due total: <strong data-testid="header-due-total">{fig(format(due))}</strong>
      {' · '}Overdue total: <strong data-testid="header-overdue-total">{fig(format(overdue.total))}</strong>
      {' · '}My due total: <strong data-testid="my-due-total">{me ? (myDue === undefined ? NA : fig(format(myDue))) : ''}</strong>
      {' · '}My overdue total: <strong data-testid="my-overdue-total">{me && myOverdue !== undefined ? fig(format(myOverdue)) : ''}</strong>
      {' · '}My crew due total: <strong data-testid="my-crew-due-total">{myCrewDue !== undefined ? fig(format(myCrewDue)) : ''}</strong>
      {' · '}Watched due total: <strong data-testid="watched-due-total">{fig(format(watchedDue))}</strong>
      {' · '}My reviews: <strong data-testid="my-reviews-count">{reviewsAssignedTo(claims, user)}</strong>
    </header>
  );
}

export const contribution = HomePage.fill({ order: -100, Component: Header });
