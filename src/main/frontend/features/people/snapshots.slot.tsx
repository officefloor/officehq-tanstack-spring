import { PeopleHead, PersonCells } from '../../slots/defs/personRow';
import { usePeople } from './people';

function SnapshotsHead() {
  return <th>Snapshots</th>;
}

// The person's snapshot lines: one per SNAPSHOT written for them as the sheet's today moved on, oldest first, as
// "<the day being left> <due-total>".
function PersonSnapshots({ sheet, personId }: { sheet: string; personId: number }) {
  const people = usePeople(sheet);
  const person = people.data?.find((p) => p.id === personId);
  return (
    <td>
      {(person?.snapshots ?? []).map((s, i) => (
        <div key={i} data-testid="person-snapshot-line">
          {s.day} {s.dueTotal}
        </div>
      ))}
    </td>
  );
}

export const contributions = [
  PeopleHead.fill({ order: 15.5, Component: SnapshotsHead }),
  PersonCells.fill({ order: 15.5, Component: PersonSnapshots }),
];
