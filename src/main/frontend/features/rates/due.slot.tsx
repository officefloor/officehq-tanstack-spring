import { HomeMain } from '../../slots/defs/homeMain';
import { PersonColumnCells, PersonColumnHeads } from '../../slots/defs/personColumns';
import { claimed, formatCents, toCents, useClaims } from '../claims/claimsQuery';
import type { Claim } from '../claims/claimsQuery';
import type { Person } from '../people/peopleQuery';
import { usePeople } from '../people/peopleQuery';
import { useCurrentUser, useSheetId } from '../session/session';
import { useSheet } from '../sheet/sheetQuery';
import { due, rateFor, useRates } from './ratesQuery';
import type { Rate } from './ratesQuery';

/** A person's due-total: their claimed x their grade's rate / 100, rounded half up; n/a with no rate. */
function dueTotal(person: Person, claims: Claim[], rates: Rate[]): string {
  return due(claimed(claims.filter((c) => c.personId === person.id)), rateFor(rates, person.grade));
}

// The "Due" column of the people table: each person's due-total.
function DueCell({ person, sheetId, user }: { person: Person; sheetId: string; user: string }) {
  const claims = useClaims(sheetId, user);
  const rates = useRates(sheetId, user);
  return (
    <td data-testid="person-due-total">
      {claims.data && rates.data ? dueTotal(person, claims.data, rates.data) : ''}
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

  if (!user || !sheet.data) return null;

  let total = '';
  if (people.data && claims.data && rates.data) {
    let cents = 0;
    for (const p of people.data) {
      const d = dueTotal(p, claims.data, rates.data);
      if (rateFor(rates.data, p.grade) !== undefined) cents += toCents(d);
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
