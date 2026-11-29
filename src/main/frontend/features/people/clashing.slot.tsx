import { PeopleHead, PersonCells } from '../../slots/defs/personRow';
import { usePeople } from './people';

function ClashingHead() {
  return <th>Clashing</th>;
}

// Whether the person's name or an alias is already used, as a name or alias, on another sheet of the sheet's tree
// (its ancestors and descendants). A clashing person is kept as they are, but every edit of them through the person
// form is refused until it renames them to a name that does not clash.
function PersonClashing({ sheet, personId }: { sheet: string; personId: number }) {
  const people = usePeople(sheet);
  const person = people.data?.find((p) => p.id === personId);
  return <td data-testid="person-clashing">{person?.clashing ? 'yes' : 'no'}</td>;
}

export const contributions = [
  PeopleHead.fill({ order: 38.5, Component: ClashingHead }),
  PersonCells.fill({ order: 38.5, Component: PersonClashing }),
];
