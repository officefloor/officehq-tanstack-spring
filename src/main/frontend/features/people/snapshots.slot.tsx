import { PersonColumnHeads, PersonColumns } from '../../slots/defs/personColumns';
import type { Person } from './people';

// Snapshot lines: on a person's row one line per SNAPSHOT written for them when the sheet's today
// moved, oldest first, as "<the day being left> <due-total>".

function SnapshotsHead() {
  return <th>Snapshots</th>;
}

function PersonSnapshots({ person }: { person: Person }) {
  return (
    <td>
      {(person.snapshots ?? []).map((line, i) => (
        <div key={i} data-testid="person-snapshot-line">{line}</div>
      ))}
    </td>
  );
}

export const contributions = [
  PersonColumnHeads.fill({ order: 57, Component: SnapshotsHead }),
  PersonColumns.fill({ order: 57, Component: PersonSnapshots }),
];
