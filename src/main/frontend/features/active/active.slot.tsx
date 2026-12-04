import { PersonColumnCells, PersonColumnHeads } from '../../slots/defs/personColumns';
import type { Person } from '../people/peopleQuery';
import { useClaims } from '../claims/claimsQuery';
import { useSheetToday } from '../sheet/sheetQuery';
import { isActive } from './active';

// The "Active" column of the people table: yes when the person has a recent open claim that counts.
function ActiveCell({ person, sheetId, user }: { person: Person; sheetId: string; user: string }) {
  const claims = useClaims(sheetId, user);
  const today = useSheetToday(sheetId, user);
  return (
    <td data-testid="person-active">
      {claims.data && today ? (isActive(person, claims.data, today) ? 'yes' : 'no') : ''}
    </td>
  );
}

export const contributions = [
  PersonColumnHeads.fill({ order: 17, Component: () => <th>Active</th> }),
  PersonColumnCells.fill({ order: 17, Component: ActiveCell }),
];
