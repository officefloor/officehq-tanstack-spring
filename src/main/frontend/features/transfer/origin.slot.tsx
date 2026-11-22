import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import type { Person } from '../people/people';

/** The sheet a transferred person came from; blank for anyone else. */
function OriginCell({ person }: { user: string; sheet: string; person: Person }) {
  return (
    <td>
      <span data-testid="person-origin">{person.origin ?? ''}</span>
    </td>
  );
}

export const contributions = [
  PersonColumns.fill({ order: 97, Component: () => <th>Came from</th> }),
  PersonCells.fill({ order: 97, Component: OriginCell }),
];
