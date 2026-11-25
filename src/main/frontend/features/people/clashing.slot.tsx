import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import type { Person } from './usePeople';

/**
 * Whether the person clashes: their name or an alias is in use on another sheet of the sheet's tree
 * (its ancestors and descendants). Every edit of a clashing person is refused until it renames them
 * to a name that does not clash.
 */
function PersonClashing({ person }: { sheetId: string; user: string; person: Person }) {
  return <td data-testid="person-clashing">{person.clashing ? 'yes' : 'no'}</td>;
}

export const contributions = [
  PersonColumns.fill({ order: 6, Component: () => <th>Clashing</th> }),
  PersonCells.fill({ order: 6, Component: PersonClashing }),
];
