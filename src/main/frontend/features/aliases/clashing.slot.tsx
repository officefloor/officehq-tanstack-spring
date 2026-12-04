import { PersonColumnCells, PersonColumnHeads } from '../../slots/defs/personColumns';
import type { Person } from '../people/peopleQuery';

// The "Clashing" column of the people table: whether the person's name or an alias is used on
// another sheet of the sheet's tree (its ancestors and their descendants). A clashing person was
// there before the clash; every edit of them is refused until it renames them out of it.
function ClashingCell({ person }: { person: Person }) {
  return (
    <td>
      <span data-testid="person-clashing">{person.clashing ? 'yes' : 'no'}</span>
    </td>
  );
}

export const contributions = [
  PersonColumnHeads.fill({ order: 5.5, Component: () => <th>Clashing</th> }),
  PersonColumnCells.fill({ order: 5.5, Component: ClashingCell }),
];
