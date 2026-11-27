import { PersonColumnHeads, PersonColumns } from '../../slots/defs/personColumns';
import type { Person } from './people';

// Clashing: on a person's row whether their name or an alias is also used, as a name or alias, on
// another sheet of the sheet's tree (its ancestors and descendants). Such a person's edits are refused
// until they are renamed to a name that does not clash.

function ClashingHead() {
  return <th>Clashing</th>;
}

function PersonClashing({ person }: { person: Person }) {
  return <td data-testid="person-clashing">{person.clashing ? 'yes' : 'no'}</td>;
}

export const contributions = [
  PersonColumnHeads.fill({ order: 6, Component: ClashingHead }),
  PersonColumns.fill({ order: 6, Component: PersonClashing }),
];
