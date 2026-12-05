import { Col } from '../columns/columns';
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
  return <Col id="claimed"><td data-testid="person-claimed">{claims.data ? claimed(mine, held, today) : ''}</td></Col>;
}

export const contributions = [
  PersonColumnHeads.fill({ order: 10, Component: () => <Col id="claimed"><th>Claimed</th></Col> }),
  PersonColumnCells.fill({ order: 10, Component: ClaimedCell }),
];
