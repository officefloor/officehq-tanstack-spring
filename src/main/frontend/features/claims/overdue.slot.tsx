import { HomeMain } from '../../slots/defs/homeMain';
import { PersonColumnCells, PersonColumnHeads } from '../../slots/defs/personColumns';
import type { Person } from '../people/peopleQuery';
import { usePeople } from '../people/peopleQuery';
import { claimDue, NA, rateFor, useRates } from '../rates/ratesQuery';
import type { Rate } from '../rates/ratesQuery';
import { useCurrentUser, useSheetId } from '../session/session';
import { useFloor, useTerms } from '../settings/settingsQuery';
import { useSheet, useSheetToday } from '../sheet/sheetQuery';
import { countsLive, formatCents, toCents, useClaims } from './claimsQuery';
import type { Claim } from './claimsQuery';
import { isOverdue } from './overdue';

type Overdue = { count: number; cents: number };

/**
 * A person's overdue figures: how many of their counting claims are overdue (OPEN, due-by before
 * the sheet's today), and the sum of those claims' figures as each shows it, skipping n/a. While the
 * person is on hold their OPEN claims do not count.
 */
function overdueOf(person: Person, claims: Claim[], rates: Rate[], floor: string, terms: number, today: string): Overdue {
  const held = person.held ? new Set([person.id]) : new Set<number>();
  let count = 0;
  let cents = 0;
  for (const c of claims) {
    if (c.personId !== person.id || !countsLive(c, held) || !isOverdue(c, terms, today)) continue;
    count += 1;
    const d = claimDue(c, rateFor(rates, person.grade, c.date), floor);
    if (d !== NA) cents += toCents(d);
  }
  return { count, cents };
}

function useOverdueInputs(sheetId: string, user: string, enabled = true) {
  const claims = useClaims(sheetId, user, enabled);
  const rates = useRates(sheetId, user, enabled);
  const floor = useFloor(sheetId, user, enabled);
  const terms = useTerms(sheetId, user, enabled);
  const today = useSheetToday(sheetId, user);
  if (!claims.data || !rates.data || !floor || terms === undefined || !today) return undefined;
  return { claims: claims.data, rates: rates.data, floor, terms, today };
}

// The "Overdue" columns of the people table: each person's overdue count and overdue-total.
function OverdueCells({ person, sheetId, user }: { person: Person; sheetId: string; user: string }) {
  const inputs = useOverdueInputs(sheetId, user);
  const o = inputs ? overdueOf(person, inputs.claims, inputs.rates, inputs.floor, inputs.terms, inputs.today) : undefined;
  return (
    <>
      <td data-testid="person-overdue-count">{o ? String(o.count) : ''}</td>
      <td data-testid="person-overdue-total">{o ? formatCents(o.cents) : ''}</td>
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
    let n = 0;
    let cents = 0;
    for (const p of people.data) {
      const o = overdueOf(p, inputs.claims, inputs.rates, inputs.floor, inputs.terms, inputs.today);
      n += o.count;
      cents += o.cents;
    }
    count = String(n);
    total = formatCents(cents);
  }

  return (
    <section data-testid="rollup-overdue">
      Overdue: <strong data-testid="rollup-overdue-count">{count}</strong> claims, total{' '}
      <strong data-testid="rollup-overdue-total">{total}</strong>
    </section>
  );
}

export const contributions = [
  PersonColumnHeads.fill({ order: 16, Component: () => (<><th>Overdue</th><th>Overdue total</th></>) }),
  PersonColumnCells.fill({ order: 16, Component: OverdueCells }),
  HomeMain.fill({ order: 22, Component: OverdueTotal }),
];
