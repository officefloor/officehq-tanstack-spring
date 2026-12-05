import { PersonColumnCells, PersonColumnHeads } from '../../slots/defs/personColumns';
import type { Person } from '../people/peopleQuery';
import { useSnapshots } from './snapshotsQuery';

// The "Snapshots" column of the people table: one line per SNAPSHOT written for the person (each
// change of the sheet's today), oldest first, as <the day being left> <due-total>.
function SnapshotsCell({ person, sheetId, user }: { person: Person; sheetId: string; user: string }) {
  const snapshots = useSnapshots(sheetId, user);
  const lines = (snapshots.data ?? []).filter((s) => s.personId === person.id);
  return (
    <td>
      <ul>
        {lines.map((s, i) => (
          <li key={i} data-testid="person-snapshot-line">
            {`${s.day} ${s.dueTotal}`}
          </li>
        ))}
      </ul>
    </td>
  );
}

export const contributions = [
  PersonColumnHeads.fill({ order: 64, Component: () => <th>Snapshots</th> }),
  PersonColumnCells.fill({ order: 64, Component: SnapshotsCell }),
];
