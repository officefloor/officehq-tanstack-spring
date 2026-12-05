import { Col } from '../columns/columns';
import { HomeMain } from '../../slots/defs/homeMain';
import { PersonColumnCells, PersonColumnHeads } from '../../slots/defs/personColumns';
import { formatCents, toCents, useClaims } from '../claims/claimsQuery';
import type { Person } from '../people/peopleQuery';
import { usePeople } from '../people/peopleQuery';
import { useCurrentUser, useSheetId } from '../session/session';
import { useSheet, useSheetToday } from '../sheet/sheetQuery';
import { useFloor, useLate, useScoreThresholds } from '../settings/settingsQuery';
import { agedDue, dueTotal, excess, monthDue, splitDue, tagDue, trimmedSum } from './dueTotal';
import { NA, useRates } from './ratesQuery';
import type { Rate } from './ratesQuery';
import type { Claim } from '../claims/claimsQuery';
import type { Late } from '../claims/overdue';
import { overdueOf } from '../claims/overdue.slot';

/** Integer division rounded half to even. */
function divHalfEven(n: number, d: number): number {
  const q = Math.floor(n / d);
  const r = n - q * d;
  if (2 * r > d || (2 * r === d && q % 2 !== 0)) return q + 1;
  return q;
}

/** A person's score: their settled figures (cents, corrections left out) / 100, minus 5 per counting overdue claim,
 *  rounded half to even to a whole number. */
export function scoreOf(person: Person, claims: Claim[], rates: Rate[], today: string, floor: string, late: Late): number {
  const settled = splitDue(person, claims, rates, today, floor, late, true).settled;
  const overdue = overdueOf(person, claims, rates, floor, late).count;
  // in hundredths of a point: settled cents / 100 -> points = settled / 10000
  const v = divHalfEven(settled - 50000 * overdue, 10000);
  return v === 0 ? 0 : v;
}

// The "Score" column of the people table.
function ScoreCell({ person, sheetId, user }: { person: Person; sheetId: string; user: string }) {
  const claims = useClaims(sheetId, user);
  const rates = useRates(sheetId, user);
  const today = useSheetToday(sheetId, user);
  const floor = useFloor(sheetId, user);
  const late = useLate(sheetId, user);
  return (
    <td data-testid="person-score">
      {claims.data && rates.data && today && floor && late ? String(scoreOf(person, claims.data, rates.data, today, floor, late)) : ''}
    </td>
  );
}

/** A score's band: HIGH at or above the high threshold, MID at or above the mid one, else LOW;
 *  blank while either threshold is blank. */
export function bandOf(score: number, mid: number | null, high: number | null): string {
  if (mid === null || high === null) return '';
  if (score >= high) return 'HIGH';
  if (score >= mid) return 'MID';
  return 'LOW';
}

// The "Band" column of the people table: the person's score band.
function BandCell({ person, sheetId, user }: { person: Person; sheetId: string; user: string }) {
  const claims = useClaims(sheetId, user);
  const rates = useRates(sheetId, user);
  const today = useSheetToday(sheetId, user);
  const floor = useFloor(sheetId, user);
  const late = useLate(sheetId, user);
  const t = useScoreThresholds(sheetId, user);
  return (
    <td data-testid="person-band">
      {claims.data && rates.data && today && floor && late && t
        ? bandOf(scoreOf(person, claims.data, rates.data, today, floor, late), t.mid, t.high) : ''}
    </td>
  );
}

// The "Due" column of the people table: each person's due-total.
function DueCell({ person, sheetId, user }: { person: Person; sheetId: string; user: string }) {
  const claims = useClaims(sheetId, user);
  const rates = useRates(sheetId, user);
  const today = useSheetToday(sheetId, user);
  const floor = useFloor(sheetId, user);
  const late = useLate(sheetId, user);
  const people = usePeople(sheetId, user, true);
  return (
    <Col id="due-total">
      <td data-testid="person-due-total">
        {claims.data && rates.data && today && floor && late && people.data
          ? dueTotal(person, claims.data, rates.data, today, floor, late, people.data) : ''}
      </td>
    </Col>
  );
}

// The "Excess" column of the people table: by how much each person's figures are above the cap.
function ExcessCell({ person, sheetId, user }: { person: Person; sheetId: string; user: string }) {
  const claims = useClaims(sheetId, user);
  const rates = useRates(sheetId, user);
  const today = useSheetToday(sheetId, user);
  const floor = useFloor(sheetId, user);
  const late = useLate(sheetId, user);
  const people = usePeople(sheetId, user, true);
  return (
    <Col id="excess">
      <td data-testid="person-excess">
        {claims.data && rates.data && today && floor && late && people.data
          ? excess(person, claims.data, rates.data, today, floor, late, people.data) : ''}
      </td>
    </Col>
  );
}

// The "Aged" columns of the people table: the due of each person's counting open claims, split
// by the claim's age on the sheet's today (0-30, 31-60, 61+ days).
function AgedCells({ person, sheetId, user }: { person: Person; sheetId: string; user: string }) {
  const claims = useClaims(sheetId, user);
  const rates = useRates(sheetId, user);
  const today = useSheetToday(sheetId, user);
  const floor = useFloor(sheetId, user);
  const late = useLate(sheetId, user);
  const a = claims.data && rates.data && today && floor && late
    ? agedDue(person, claims.data, rates.data, today, floor, late) : null;
  return (
    <>
      <td data-testid="person-aged-0-30">{a?.d0to30 ?? ''}</td>
      <td data-testid="person-aged-31-60">{a?.d31to60 ?? ''}</td>
      <td data-testid="person-aged-61">{a?.d61 ?? ''}</td>
    </>
  );
}

// The "Settled" and "Open" columns of the people table: the due of each person's counting
// SETTLED claims, and of their counting OPEN and PENDING claims.
function SplitCells({ person, sheetId, user }: { person: Person; sheetId: string; user: string }) {
  const claims = useClaims(sheetId, user);
  const rates = useRates(sheetId, user);
  const today = useSheetToday(sheetId, user);
  const floor = useFloor(sheetId, user);
  const late = useLate(sheetId, user);
  const people = usePeople(sheetId, user, true);
  const s = claims.data && rates.data && today && floor && late && people.data
    ? splitDue(person, claims.data, rates.data, today, floor, late, false, people.data) : null;
  return (
    <>
      <td data-testid="person-settled-total">{s ? formatCents(s.settled) : ''}</td>
      <td data-testid="person-open-total">{s ? formatCents(s.open) : ''}</td>
    </>
  );
}

/** Everyone's settled-total and open-total in cents (untrimmed). */
export function sheetSplitFigures(people: Person[], claims: Claim[], rates: Rate[], today: string, floor: string, late: Late):
  { settled: number[]; open: number[] } {
  const settled: number[] = [];
  const open: number[] = [];
  for (const p of people) {
    const f = splitDue(p, claims, rates, today, floor, late, false, people);
    settled.push(f.settled);
    open.push(f.open);
  }
  return { settled, open };
}

// The sheet's settled-total and open-total: everyone's figure added up, trimmed (see trimmedSum).
function SplitTotals() {
  const [user] = useCurrentUser();
  const [sheetId] = useSheetId();
  const sheet = useSheet(sheetId, user);
  const people = usePeople(sheetId, user, sheet.isSuccess);
  const claims = useClaims(sheetId, user, sheet.isSuccess);
  const rates = useRates(sheetId, user, sheet.isSuccess);
  const floor = useFloor(sheetId, user, sheet.isSuccess);
  const late = useLate(sheetId, user, sheet.isSuccess);

  if (!user || !sheet.data) return null;

  let settled = '';
  let open = '';
  const today = sheet.data?.today ?? '';
  if (people.data && claims.data && rates.data && today && floor && late) {
    const f = sheetSplitFigures(people.data, claims.data, rates.data, today, floor, late);
    settled = formatCents(trimmedSum(f.settled));
    open = formatCents(trimmedSum(f.open));
  }

  return (
    <section data-testid="rollup-split">
      Settled total: <strong data-testid="rollup-settled-total">{settled}</strong>, open total:{' '}
      <strong data-testid="rollup-open-total">{open}</strong>
    </section>
  );
}

// The sheet's aged due: everyone's age buckets (0-30, 31-60, 61+ days) simply added up (not trimmed).
function AgedTotals() {
  const [user] = useCurrentUser();
  const [sheetId] = useSheetId();
  const sheet = useSheet(sheetId, user);
  const people = usePeople(sheetId, user, sheet.isSuccess);
  const claims = useClaims(sheetId, user, sheet.isSuccess);
  const rates = useRates(sheetId, user, sheet.isSuccess);
  const floor = useFloor(sheetId, user, sheet.isSuccess);
  const late = useLate(sheetId, user, sheet.isSuccess);

  if (!user || !sheet.data) return null;

  let totals: string[] = ['', '', ''];
  const today = sheet.data?.today ?? '';
  if (people.data && claims.data && rates.data && today && floor && late) {
    const sums = [0, 0, 0];
    for (const p of people.data) {
      const a = agedDue(p, claims.data, rates.data, today, floor, late);
      sums[0] += toCents(a.d0to30);
      sums[1] += toCents(a.d31to60);
      sums[2] += toCents(a.d61);
    }
    totals = sums.map(formatCents);
  }

  return (
    <section data-testid="rollup-aged">
      Aged due: 0-30 days <strong data-testid="rollup-aged-0-30">{totals[0]}</strong>, 31-60 days{' '}
      <strong data-testid="rollup-aged-31-60">{totals[1]}</strong>, 61+ days{' '}
      <strong data-testid="rollup-aged-61">{totals[2]}</strong>
    </section>
  );
}

/** Everyone's due-total in cents, skipping n/a (untrimmed). */
export function sheetDueFigures(people: Person[], claims: Claim[], rates: Rate[], today: string, floor: string, late: Late): number[] {
  const figures: number[] = [];
  for (const p of people) {
    const d = dueTotal(p, claims, rates, today, floor, late, people);
    if (d !== NA) figures.push(toCents(d));
  }
  return figures;
}

/** The sheet's due-total in cents: everyone's due-total added up, skipping n/a, trimmed (see {@link trimmedSum}). */
export function sheetDueCents(people: Person[], claims: Claim[], rates: Rate[], today: string, floor: string, late: Late): number {
  return trimmedSum(sheetDueFigures(people, claims, rates, today, floor, late));
}

// The sheet's due-total: everyone's due-total added up, skipping n/a, trimmed.
function DueTotal() {
  const [user] = useCurrentUser();
  const [sheetId] = useSheetId();
  const sheet = useSheet(sheetId, user);
  const people = usePeople(sheetId, user, sheet.isSuccess);
  const claims = useClaims(sheetId, user, sheet.isSuccess);
  const rates = useRates(sheetId, user, sheet.isSuccess);
  const floor = useFloor(sheetId, user, sheet.isSuccess);
  const late = useLate(sheetId, user, sheet.isSuccess);

  if (!user || !sheet.data) return null;

  let total = '';
  const today = sheet.data?.today ?? '';
  if (people.data && claims.data && rates.data && today && floor && late) {
    total = formatCents(sheetDueCents(people.data, claims.data, rates.data, today, floor, late));
  }

  return (
    <section data-testid="rollup-due">
      Due total: <strong data-testid="rollup-due-total">{total}</strong>
    </section>
  );
}

// The sheet's due per tag: for every tag used on its claims, the due of the counting claims carrying it.
function TagTotals() {
  const [user] = useCurrentUser();
  const [sheetId] = useSheetId();
  const sheet = useSheet(sheetId, user);
  const people = usePeople(sheetId, user, sheet.isSuccess);
  const claims = useClaims(sheetId, user, sheet.isSuccess);
  const rates = useRates(sheetId, user, sheet.isSuccess);
  const floor = useFloor(sheetId, user, sheet.isSuccess);
  const late = useLate(sheetId, user, sheet.isSuccess);

  if (!user || !sheet.data) return null;
  const today = sheet.data?.today ?? '';
  const rows = people.data && claims.data && rates.data && today && floor && late
    ? tagDue(people.data, claims.data, rates.data, today, floor, late) : [];

  return (
    <section data-testid="rollup-tags">
      Due by tag:{' '}
      {rows.map((r, i) => (
        <span key={r.tag}>
          {i > 0 ? ', ' : ''}
          {r.tag}: <strong data-testid={`tag-${r.tag}-due-total`}>{r.total}</strong>
        </span>
      ))}
    </section>
  );
}

// The sheet's due per calendar month: for every month (yyyy-mm) any claim is dated in, the due of
// the counting claims dated in it.
function MonthTotals() {
  const [user] = useCurrentUser();
  const [sheetId] = useSheetId();
  const sheet = useSheet(sheetId, user);
  const people = usePeople(sheetId, user, sheet.isSuccess);
  const claims = useClaims(sheetId, user, sheet.isSuccess);
  const rates = useRates(sheetId, user, sheet.isSuccess);
  const floor = useFloor(sheetId, user, sheet.isSuccess);
  const late = useLate(sheetId, user, sheet.isSuccess);

  if (!user || !sheet.data) return null;
  const today = sheet.data?.today ?? '';
  const rows = people.data && claims.data && rates.data && today && floor && late
    ? monthDue(people.data, claims.data, rates.data, today, floor, late) : [];

  return (
    <section data-testid="rollup-months">
      Due by month:{' '}
      {rows.map((r, i) => (
        <span key={r.month}>
          {i > 0 ? ', ' : ''}
          {r.month}: <strong data-testid={`month-${r.month}-due-total`}>{r.total}</strong>
        </span>
      ))}
    </section>
  );
}

export const contributions = [
  PersonColumnHeads.fill({ order: 15, Component: () => <Col id="due-total"><th>Due</th></Col> }),
  PersonColumnCells.fill({ order: 15, Component: DueCell }),
  PersonColumnHeads.fill({ order: 15.5, Component: () => <Col id="excess"><th>Excess</th></Col> }),
  PersonColumnCells.fill({ order: 15.5, Component: ExcessCell }),
  PersonColumnHeads.fill({
    order: 15.6,
    Component: () => (<><th>0-30 days</th><th>31-60 days</th><th>61+ days</th></>),
  }),
  PersonColumnCells.fill({ order: 15.6, Component: AgedCells }),
  PersonColumnHeads.fill({ order: 15.65, Component: () => (<><th>Settled</th><th>Open</th></>) }),
  PersonColumnCells.fill({ order: 15.65, Component: SplitCells }),
  PersonColumnHeads.fill({ order: 15.66, Component: () => <th>Score</th> }),
  PersonColumnCells.fill({ order: 15.66, Component: ScoreCell }),
  PersonColumnHeads.fill({ order: 15.67, Component: () => <th>Band</th> }),
  PersonColumnCells.fill({ order: 15.67, Component: BandCell }),
  HomeMain.fill({ order: 21, Component: DueTotal }),
  HomeMain.fill({ order: 21.1, Component: SplitTotals }),
  HomeMain.fill({ order: 21.15, Component: AgedTotals }),
  HomeMain.fill({ order: 21.2, Component: TagTotals }),
  HomeMain.fill({ order: 21.3, Component: MonthTotals }),
];
