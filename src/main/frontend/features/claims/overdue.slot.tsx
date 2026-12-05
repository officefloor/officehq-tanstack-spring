import { Col } from '../columns/columns';
import { HomeMain } from '../../slots/defs/homeMain';
import { PersonColumnCells, PersonColumnHeads } from '../../slots/defs/personColumns';
import type { Person } from '../people/peopleQuery';
import { gradeOn, usePeople } from '../people/peopleQuery';
import { claimDue, NA, useRates, claimRate } from '../rates/ratesQuery';
import type { Rate } from '../rates/ratesQuery';
import { useCurrentUser, useSheetId } from '../session/session';
import { useFloor, useLate } from '../settings/settingsQuery';
import { useSheet } from '../sheet/sheetQuery';
import { countsLive, formatCents, holdsOf, toCents, useClaims } from './claimsQuery';
import type { Claim } from './claimsQuery';
import { isOverdue } from './overdue';
import { trimmedSum } from '../rates/dueTotal';
import type { Late } from './overdue';

type Overdue = { count: number; cents: number };

/**
 * A person's overdue figures: how many of their counting claims are overdue (OPEN, due-by before
 * the sheet's today), and the sum of those claims' dues as each shows it (late charge included), skipping n/a. Their open
 * claims dated within one of their holds still count.
 */
export function overdueOf(person: Person, claims: Claim[], rates: Rate[], floor: string, late: Late): Overdue {
  const held = holdsOf([person]);
  let count = 0;
  let cents = 0;
  for (const c of claims) {
    if (c.personId !== person.id || !countsLive(c, held, late.today) || !isOverdue(c, late.today, late)) continue;
    count += 1;
    const d = claimDue(c, claimRate(rates, gradeOn(person, c.date), c), floor, late);
    if (d !== NA) cents += toCents(d);
  }
  return { count, cents };
}

/** The sheet's overdue figures: everyone's added up (the total trimmed, see {@link trimmedSum}). */
/** Everyone's overdue-total in cents (untrimmed). */
export function sheetOverdueFigures(people: Person[], claims: Claim[], rates: Rate[], floor: string, late: Late): number[] {
  return people.map((p) => overdueOf(p, claims, rates, floor, late).cents);
}

export function sheetOverdue(people: Person[], claims: Claim[], rates: Rate[], floor: string, late: Late): Overdue {
  let count = 0;
  const figures: number[] = [];
  for (const p of people) {
    const o = overdueOf(p, claims, rates, floor, late);
    count += o.count;
    figures.push(o.cents);
  }
  // the overdue-total leaves out the highest and lowest person's figure (three or more); the count is not trimmed
  return { count, cents: trimmedSum(figures) };
}

export function useOverdueInputs(sheetId: string, user: string, enabled = true) {
  const claims = useClaims(sheetId, user, enabled);
  const rates = useRates(sheetId, user, enabled);
  const floor = useFloor(sheetId, user, enabled);
  const late = useLate(sheetId, user, enabled);
  if (!claims.data || !rates.data || !floor || !late) return undefined;
  return { claims: claims.data, rates: rates.data, floor, late };
}

// The "Overdue" columns of the people table: each person's overdue count and overdue-total.
function OverdueCells({ person, sheetId, user }: { person: Person; sheetId: string; user: string }) {
  const inputs = useOverdueInputs(sheetId, user);
  const o = inputs ? overdueOf(person, inputs.claims, inputs.rates, inputs.floor, inputs.late) : undefined;
  return (
    <>
      <Col id="overdue-count"><td data-testid="person-overdue-count">{o ? String(o.count) : ''}</td></Col>
      <Col id="overdue-total"><td data-testid="person-overdue-total">{o ? formatCents(o.cents) : ''}</td></Col>
    </>
  );
}

// The sheet's overdue count and overdue-total: everyone's added up.
function OverdueTotal() {
  const [user] = useCurrentUser();
  const [sheetId] = useSheetId();
  const sheet = useSheet(sheetId, user);
  const people = usePeople(sheetId, user, sheet.isSuccess);
  const inputs = useOverdueInputs(sheetId, user, sheet.isSuccess);

  if (!user || !sheet.data) return null;

  let count = '';
  let total = '';
  if (people.data && inputs) {
    const o = sheetOverdue(people.data, inputs.claims, inputs.rates, inputs.floor, inputs.late);
    count = String(o.count);
    total = formatCents(o.cents);
  }

  return (
    <section data-testid="rollup-overdue">
      Overdue: <strong data-testid="rollup-overdue-count">{count}</strong> claims, total{' '}
      <strong data-testid="rollup-overdue-total">{total}</strong>
    </section>
  );
}

export const contributions = [
  PersonColumnHeads.fill({ order: 16, Component: () => (<><Col id="overdue-count"><th>Overdue</th></Col><Col id="overdue-total"><th>Overdue total</th></Col></>) }),
  PersonColumnCells.fill({ order: 16, Component: OverdueCells }),
  HomeMain.fill({ order: 22, Component: OverdueTotal }),
];
