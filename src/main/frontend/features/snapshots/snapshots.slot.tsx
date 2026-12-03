import { PersonHead, PersonRow } from '../../slots/defs/personRow';
import { usePeople } from '../people/usePeople';

function SnapshotsHead() {
  return <th>Snapshots</th>;
}

/**
 * The person's snapshot lines: one per SNAPSHOT written for them as the sheet's today changed,
 * oldest first, as "<the day being left> <due-total>".
 */
function PersonSnapshots({ sheetId, personId }: { sheetId: string; personId: number }) {
  const person = (usePeople(sheetId).data ?? []).find((p) => p.id === personId);
  return (
    <td>
      <ul>
        {(person?.snapshots ?? []).map((s, i) => (
          <li key={i} data-testid="person-snapshot-line">
            {`${s.day} ${s.dueTotal}`}
          </li>
        ))}
      </ul>
    </td>
  );
}

export const contributions = [
  PersonHead.fill({ order: 15.2, Component: SnapshotsHead }),
  PersonRow.fill({ order: 15.2, Component: PersonSnapshots }),
];
