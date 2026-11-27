import { PersonColumnHeads, PersonColumns } from '../../slots/defs/personColumns';
import type { Person } from './people';

// Origin: on a transferred person's row the id of the sheet they came from; nothing for anyone
// added on this sheet.

function OriginHead() {
  return <th>From sheet</th>;
}

function PersonOrigin({ person }: { person: Person }) {
  return <td data-testid="person-origin">{person.origin ?? ''}</td>;
}

export const contributions = [
  PersonColumnHeads.fill({ order: 7, Component: OriginHead }),
  PersonColumns.fill({ order: 7, Component: PersonOrigin }),
];
