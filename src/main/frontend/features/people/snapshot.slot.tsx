import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import type { Person } from './usePeople';

/**
 * A person's snapshot lines: one per SNAPSHOT written for them (each change of the sheet's
 * today), oldest first, as the day being left and their due-total as it stood on it.
 */
function PersonSnapshots({ person }: { person: Person }) {
  return (
    <td>
      <ul>
        {(person.snapshots ?? []).map((s, i) => (
          <li key={i} data-testid="person-snapshot-line">
            {s.day} {s.dueTotal}
          </li>
        ))}
      </ul>
    </td>
  );
}

export const contributions = [
  PersonColumns.fill({ order: 35, Component: () => <th>Snapshots</th> }),
  PersonCells.fill({ order: 35, Component: PersonSnapshots }),
];
