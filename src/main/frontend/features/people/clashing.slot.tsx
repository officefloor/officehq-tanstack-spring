import { PersonCells, PersonHead } from '../../slots/defs/personRow';
import type { PersonView } from './usePeople';

function ClashingHead() {
  return <th>Clashing</th>;
}

// Whether the person's name or an alias is also used as a name or alias on another sheet of the
// sheet's tree (its ancestors and every sheet under its topmost one). A clashing person keeps their
// name, but the person form refuses every edit of them until it renames them to one that does not clash.
function PersonClashing({ person }: { sheetId: string; user: string; person: PersonView }) {
  return <td data-testid="person-clashing">{person.clashing ? 'yes' : 'no'}</td>;
}

export const contributions = [
  PersonHead.fill({ order: 53, Component: ClashingHead }),
  PersonCells.fill({ order: 53, Component: PersonClashing }),
];
