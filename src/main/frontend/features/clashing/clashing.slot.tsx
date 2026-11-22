import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import type { Person } from '../people/people';

/**
 * Whether the person's name or an alias is already a name or alias on another sheet of the sheet's
 * tree (its ancestors, its descendants and theirs). Such a person is kept as they are, but every edit
 * of them is refused until it renames them out of the clash.
 */
function ClashingCell({ person }: { person: Person }) {
  return <td data-testid="person-clashing">{person.clashing ? 'yes' : 'no'}</td>;
}

export const contributions = [
  PersonColumns.fill({ order: 6, Component: () => <th>Clashing</th> }),
  PersonCells.fill({ order: 6, Component: ClashingCell }),
];
