import { useColumnShown } from '../columns/columns';
import { HomePage } from '../../slots/defs/homePage';
import { PeopleHead, PersonCells } from '../../slots/defs/personRow';
import { concerns, counts, partOf, useClaims, type Claim } from '../claims/claims';
import { gradesOf, heldOf, usePeople, type Person } from '../people/people';
import { useSheetToday } from '../sheet/today';
import { useCap, useFloor, useLate } from '../settings/settings';
import { NA, claimDue, type Late, format, hundredths, rateOn, useRates, type Rate, type OnDate } from './rates';
import { useFigures } from '../locale/locale';
import { usePools, type Pool } from '../pools/pools';
import { personCutTotal } from '../pools/cuts.slot';

/** The sheet's cap as the due-totals are held to it: its amount (two decimals) in force on a date (undefined: no cap
 *  then) and the pools whose cuts it also covers. A person's cap is the one in force on the date of their latest
 *  claim that counts. */
export type DueCap = { amountOn: (date: string) => string | undefined; pools: Pool[] } | undefined;

/** The sheet's cap ({@link DueCap}): the cap covers a person's due-total plus their cut total. */
export function useDueCap(sheet: string): DueCap {
  const capOn = useCap(sheet);
  const pools = usePools(sheet);
  return { amountOn: capOn, pools: pools.data ?? [] };
}

/** The date of a person's latest own claim that counts; undefined when none counts. */
function latestCounted(person: Person, claims: Claim[]): string | undefined {
  let latest: string | undefined;
  for (const c of claims) {
    if (c.personId !== person.id || !counts(c, heldOf(person))) continue;
    if (latest === undefined || c.date > latest) latest = c.date;
  }
  return latest;
}

/** The sum of a person's figures in hundredths, before the cap: the sum of their counted (OPEN, PENDING and SETTLED; not an open one dated within a hold) claims' already-rounded due
 *  figures — a settled claim's fixed figure, else the figure a statement bound it to, otherwise its live due — 0.00
 *  with nothing that counts. It is undefined (n/a) when the grade in force on the sheet's today has no rate then, unless
 *  a counted claim has a figure (a fixed one, or a live one at a grade dated before):
 *  then it is the sum of the figures there are. */
export function personSum(person: Person, claims: Claim[], rates: Rate[] | undefined, today: string | undefined,
                   floor: OnDate, late: Late, people?: Person[]): bigint | undefined {
  const rateToday = rateOn(rates, person.grade, today);
  const dues = personParts(person, claims, rates, floor, late, people).map(({ part }) => part);
  if (rateToday === undefined && dues.every((d) => d === undefined)) return undefined;
  return dues.reduce<bigint>((s, d) => s + (d ?? 0n), 0n);
}

/** A person's parts, in hundredths (undefined: n/a), of the counted claims that concern them: their own claims (less
 *  the parts of the people they are shared with) and their parts of the claims shared with them — each counted as it
 *  counts for its own person, its due worked out at its own person's grades. */
export function personParts(person: Person, claims: Claim[], rates: Rate[] | undefined, floor: OnDate, late: Late,
                            people?: Person[]): { claim: Claim; part: bigint | undefined }[] {
  const out: { claim: Claim; part: bigint | undefined }[] = [];
  for (const c of claims) {
    if (!concerns(c, person.id)) continue;
    const owner = c.personId === person.id ? person : people?.find((p) => p.id === c.personId);
    if (owner === undefined || !counts(c, heldOf(owner))) continue;
    const gradeOf = (id: number) => gradesOf(id === person.id ? person : people?.find((p) => p.id === id));
    out.push({ claim: c, part: partOf(c, person.id, claimDue(c, gradesOf(owner), rates, floor, late), { gradeOf, rates, late }) });
  }
  return out;
}

/** A person's sum held to their cap (the one in force on their latest counted claim's date) less their cut total, not
 *  below 0.00 (undefined: no cap); an n/a one is not capped. */
function capped(sum: bigint | undefined, cap: DueCap, person: Person, claims: Claim[]): bigint | undefined {
  if (sum === undefined || cap === undefined) return sum;
  const latest = latestCounted(person, claims);
  const amount = latest === undefined ? undefined : cap.amountOn(latest);
  if (amount === undefined) return sum;
  const personId = person.id;
  let most = hundredths(amount) - personCutTotal(cap.pools, personId);
  if (most < 0n) most = 0n;
  return sum > most ? most : sum;
}

/** The sum of a person's figures in hundredths, before the cap: the sum of their figures ({@link personSum}) held to the sheet's cap; undefined
 *  (n/a) when that sum is, which is not capped. Everything that adds up due-totals adds this one. */
export function personDue(person: Person, claims: Claim[], rates: Rate[] | undefined, today: string | undefined,
                          floor: OnDate, late: Late, cap: DueCap, people?: Person[]): bigint | undefined {
  return capped(personSum(person, claims, rates, today, floor, late, people), cap, person, claims);
}

/** A person's excess in hundredths: how far the sum of their figures is above the cap less their cut total; 0 otherwise (or n/a). */
export function personExcess(person: Person, claims: Claim[], rates: Rate[] | undefined, today: string | undefined,
                             floor: OnDate, late: Late, cap: DueCap, people?: Person[]): bigint {
  const sum = personSum(person, claims, rates, today, floor, late, people);
  return sum === undefined ? 0n : sum - (capped(sum, cap, person, claims) ?? sum);
}

/** The sum of a sheet's per-person figures, trimmed: with three or more figures, the single highest and the single
 *  lowest are left out. */
export function trimmedSum(figures: bigint[]): bigint {
  const sum = figures.reduce((s, f) => s + f, 0n);
  if (figures.length < 3) return sum;
  let lo = figures[0];
  let hi = figures[0];
  for (const f of figures) {
    if (f < lo) lo = f;
    if (f > hi) hi = f;
  }
  return sum - lo - hi;
}

/** The sheet's due-total in hundredths: everyone's (capped) due-total added up, skipping those that are n/a, and
 *  trimmed ({@link trimmedSum}). */
export function sheetDue(people: Person[], claims: Claim[], rates: Rate[] | undefined, today: string | undefined,
                         floor: OnDate, late: Late, cap: DueCap): bigint {
  const figures = people.map((p) => personDue(p, claims, rates, today, floor, late, cap, people))
    .filter((d): d is bigint => d !== undefined);
  return trimmedSum(figures);
}

/** Every person's due-total on the sheet (capped; undefined: n/a), by person id, as their rows show it. */
export function usePersonDues(sheet: string): Map<number, bigint | undefined> {
  const people = usePeople(sheet);
  const claims = useClaims(sheet);
  const rates = useRates(sheet);
  const today = useSheetToday(sheet);
  const floor = useFloor(sheet);
  const late = useLate(sheet);
  const cap = useDueCap(sheet);
  return new Map((people.data ?? []).map((p) =>
    [p.id, personDue(p, claims.data ?? [], rates.data, today, floor, late, cap, people.data)]));
}

function DueHead() {
  if (!useColumnShown('due-total')) return null;
  return <th>Due</th>;
}

// A person's due-total: the sum of their claims' due figures; n/a when their grade has no rate on the sheet's today and no settled figure.
function PersonDue({ sheet, personId }: { sheet: string; personId: number }) {
  const shown = useColumnShown('due-total');
  const fig = useFigures();
  const people = usePeople(sheet);
  const claims = useClaims(sheet);
  const rates = useRates(sheet);
  const person = people.data?.find((p) => p.id === personId);
  const today = useSheetToday(sheet);
  const floor = useFloor(sheet);
  const late = useLate(sheet);
  const cap = useDueCap(sheet);
  const due = person && personDue(person, claims.data ?? [], rates.data, today, floor, late, cap, people.data);
  if (!shown) return null;
  return <td data-testid="person-due-total">{due === undefined ? NA : fig(format(due))}</td>;
}

function ExcessHead() {
  if (!useColumnShown('excess')) return null;
  return <th>Excess</th>;
}

// A person's excess: how far the sum of their figures is above the sheet's cap; 0.00 when not above it (or no cap).
function PersonExcess({ sheet, personId }: { sheet: string; personId: number }) {
  const shown = useColumnShown('excess');
  const fig = useFigures();
  const people = usePeople(sheet);
  const claims = useClaims(sheet);
  const rates = useRates(sheet);
  const person = people.data?.find((p) => p.id === personId);
  const today = useSheetToday(sheet);
  const floor = useFloor(sheet);
  const late = useLate(sheet);
  const cap = useDueCap(sheet);
  const excess = person ? personExcess(person, claims.data ?? [], rates.data, today, floor, late, cap, people.data) : 0n;
  if (!shown) return null;
  return <td data-testid="person-excess">{fig(format(excess))}</td>;
}

// The sheet's due-total: everyone's due-total added up, skipping those that are n/a, trimmed of the highest and lowest
// when three or more people have one.
function DueTotal({ sheet }: { sheet: string }) {
  const fig = useFigures();
  const people = usePeople(sheet);
  const claims = useClaims(sheet);
  const rates = useRates(sheet).data;
  const floor = useFloor(sheet);
  const today = useSheetToday(sheet);
  const late = useLate(sheet);
  const cap = useDueCap(sheet);
  const total = sheetDue(people.data ?? [], claims.data ?? [], rates, today, floor, late, cap);
  return (
    <p>
      Due total: <strong data-testid="rollup-due-total">{fig(format(total))}</strong>
    </p>
  );
}

export const contributions = [
  PeopleHead.fill({ order: 15, Component: DueHead }),
  PersonCells.fill({ order: 15, Component: PersonDue }),
  PeopleHead.fill({ order: 16, Component: ExcessHead }),
  PersonCells.fill({ order: 16, Component: PersonExcess }),
  HomePage.fill({ order: 31, Component: DueTotal }),
];
