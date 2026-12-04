import { PersonColumnCells, PersonColumnHeads } from '../../slots/defs/personColumns';
import type { Person } from '../people/peopleQuery';
import { claimed, holdsOf, useClaims } from './claimsQuery';
import { useSheetToday } from '../sheet/sheetQuery';

// The "Claimed" column of the people table: the sum of each person's claims.
function ClaimedCell({ person, sheetId, user }: { person: Person; sheetId: string; user: string }) {
  const claims = useClaims(sheetId, user);
  const mine = (claims.data ?? []).filter((c) => c.personId === person.id);
  const held = holdsOf([person]);
  const today = useSheetToday(sheetId, user);
  return <td data-testid="person-claimed">{claims.data ? claimed(mine, held, today) : ''}</td>;
}

export const contributions = [
  PersonColumnHeads.fill({ order: 10, Component: () => <th>Claimed</th> }),
  PersonColumnCells.fill({ order: 10, Component: ClaimedCell }),
];
