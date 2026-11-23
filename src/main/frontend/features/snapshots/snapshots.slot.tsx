import { PeopleHead, PersonRow } from '../../slots/defs/personRow';
import type { Person } from '../people/people';

function SnapshotsHead() {
  return <th>Snapshots</th>;
}

/** The person's snapshot lines, oldest first: the day being left and their due-total on it. */
function PersonSnapshots({ person }: { sheetId: string; user: string; person: Person }) {
  return (
    <td>
      {(person.snapshots ?? []).map((s, i) => (
        <div key={i} data-testid="person-snapshot-line">
          {s.day} {s.dueTotal}
        </div>
      ))}
    </td>
  );
}

export const contributions = [
  PeopleHead.fill({ order: 51, Component: SnapshotsHead }),
  PersonRow.fill({ order: 51, Component: PersonSnapshots }),
];
