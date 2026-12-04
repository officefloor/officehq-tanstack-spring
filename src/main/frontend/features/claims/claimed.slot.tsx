import { PersonColumnCells, PersonColumnHeads } from '../../slots/defs/personColumns';
import type { Person } from '../people/peopleQuery';
import { claimed, useClaims } from './claimsQuery';

// The "Claimed" column of the people table: the sum of each person's claims.
function ClaimedCell({ person, sheetId, user }: { person: Person; sheetId: string; user: string }) {
  const claims = useClaims(sheetId, user);
  const mine = (claims.data ?? []).filter((c) => c.personId === person.id);
  const held = person.held ? new Set([person.id]) : new Set<number>();
  return <td data-testid="person-claimed">{claims.data ? claimed(mine, held) : ''}</td>;
}

export const contributions = [
  PersonColumnHeads.fill({ order: 10, Component: () => <th>Claimed</th> }),
  PersonColumnCells.fill({ order: 10, Component: ClaimedCell }),
];
