import { HomeMain } from '../../slots/defs/homeMain';
import { PersonColumnCells, PersonColumnHeads } from '../../slots/defs/personColumns';
import { countsLive, formatCents, toCents, useClaims } from '../claims/claimsQuery';
import type { Claim } from '../claims/claimsQuery';
import type { Person } from '../people/peopleQuery';
import { usePeople } from '../people/peopleQuery';
import { useCurrentUser, useSheetId } from '../session/session';
import { useSheet, useSheetToday } from '../sheet/sheetQuery';
import { useFloor, useLate } from '../settings/settingsQuery';
import type { Late } from '../claims/overdue';
import { claimDue, NA, rateFor, useRates } from './ratesQuery';
import type { Rate } from './ratesQuery';

/**
 * A person's due-total: the sum of their counting claims' figures as each claim shows it (a settled
 * claim's frozen figure, else a stated claim's bound figure, else live at the grade's rate on the
 * claim's date), skipping n/a; 0.00 with nothing that counts. When the grade has no rate on the
 * sheet's today it is n/a, unless a settled or stated claim keeps a figure: then it is the sum of
 * the figures there are. A live figure is raised to the sheet's floor; an OPEN, overdue claim's late charge is added on top. While the person is on hold their OPEN claims count for nothing.
 */
function dueTotal(person: Person, claims: Claim[], rates: Rate[], today: string, floor: string, late: Late): string {
  const held = person.held ? new Set([person.id]) : new Set<number>();
  let cents = 0;
  let keptSettled = false;
  for (const c of claims) {
    if (c.personId !== person.id || !countsLive(c, held)) continue;
    const d = claimDue(c, rateFor(rates, person.grade, c.date), floor, late);
    if (d === NA) continue;
    cents += toCents(d);
    if ((c.status === 'SETTLED' && c.settledDue !== null) || c.stated) keptSettled = true;
  }
  if (rateFor(rates, person.grade, today) === undefined && !keptSettled) return NA;
  return formatCents(cents);
}

// The "Due" column of the people table: each person's due-total.
function DueCell({ person, sheetId, user }: { person: Person; sheetId: string; user: string }) {
  const claims = useClaims(sheetId, user);
  const rates = useRates(sheetId, user);
  const today = useSheetToday(sheetId, user);
  const floor = useFloor(sheetId, user);
  const late = useLate(sheetId, user);
  return (
    <td data-testid="person-due-total">
      {claims.data && rates.data && today && floor && late ? dueTotal(person, claims.data, rates.data, today, floor, late) : ''}
    </td>
  );
}

// The sheet's due-total: everyone's due-total added up, skipping n/a.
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
    let cents = 0;
    for (const p of people.data) {
      const d = dueTotal(p, claims.data, rates.data, today, floor, late);
      if (d !== NA) cents += toCents(d);
    }
    total = formatCents(cents);
  }

  return (
    <section data-testid="rollup-due">
      Due total: <strong data-testid="rollup-due-total">{total}</strong>
    </section>
  );
}

export const contributions = [
  PersonColumnHeads.fill({ order: 15, Component: () => <th>Due</th> }),
  PersonColumnCells.fill({ order: 15, Component: DueCell }),
  HomeMain.fill({ order: 21, Component: DueTotal }),
];
