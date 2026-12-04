import { HomeMain } from '../../slots/defs/homeMain';
import { PersonColumnCells, PersonColumnHeads } from '../../slots/defs/personColumns';
import { formatCents, toCents, useClaims } from '../claims/claimsQuery';
import type { Person } from '../people/peopleQuery';
import { usePeople } from '../people/peopleQuery';
import { useCurrentUser, useSheetId } from '../session/session';
import { useSheet, useSheetToday } from '../sheet/sheetQuery';
import { useFloor, useLate } from '../settings/settingsQuery';
import { dueTotal, excess, trimmedSum } from './dueTotal';
import { NA, useRates } from './ratesQuery';
import type { Rate } from './ratesQuery';
import type { Claim } from '../claims/claimsQuery';
import type { Late } from '../claims/overdue';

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

// The "Excess" column of the people table: by how much each person's figures are above the cap.
function ExcessCell({ person, sheetId, user }: { person: Person; sheetId: string; user: string }) {
  const claims = useClaims(sheetId, user);
  const rates = useRates(sheetId, user);
  const today = useSheetToday(sheetId, user);
  const floor = useFloor(sheetId, user);
  const late = useLate(sheetId, user);
  return (
    <td data-testid="person-excess">
      {claims.data && rates.data && today && floor && late ? excess(person, claims.data, rates.data, today, floor, late) : ''}
    </td>
  );
}

/** The sheet's due-total in cents: everyone's due-total added up, skipping n/a, trimmed (see {@link trimmedSum}). */
export function sheetDueCents(people: Person[], claims: Claim[], rates: Rate[], today: string, floor: string, late: Late): number {
  const figures: number[] = [];
  for (const p of people) {
    const d = dueTotal(p, claims, rates, today, floor, late);
    if (d !== NA) figures.push(toCents(d));
  }
  return trimmedSum(figures);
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

export const contributions = [
  PersonColumnHeads.fill({ order: 15, Component: () => <th>Due</th> }),
  PersonColumnCells.fill({ order: 15, Component: DueCell }),
  PersonColumnHeads.fill({ order: 15.5, Component: () => <th>Excess</th> }),
  PersonColumnCells.fill({ order: 15.5, Component: ExcessCell }),
  HomeMain.fill({ order: 21, Component: DueTotal }),
];
