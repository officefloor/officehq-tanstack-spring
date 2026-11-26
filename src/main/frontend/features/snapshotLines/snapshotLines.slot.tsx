import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { PersonCells, PersonHead } from '../../slots/defs/personRow';
import { type PersonView } from '../people/usePeople';

/** One SNAPSHOT written for a person: the day being left and their due-total then. */
type SnapshotLineView = { personId: number; day: string; dueTotal: string };

// Keyed under the sheet, so re-loading the sheet (or changing its today) re-reads the lines.
const snapshotLinesKey = (sheetId: string) => ['sheet', sheetId, 'snapshot-lines'] as const;

function useSnapshotLines(sheetId: string) {
  return useQuery({
    queryKey: snapshotLinesKey(sheetId),
    queryFn: () => getJson<SnapshotLineView[]>(`/api/sheets/${encodeURIComponent(sheetId)}/snapshot-lines`),
  });
}

function SnapshotLinesHead() {
  return <th>Snapshots</th>;
}

// The person's snapshot lines, oldest first: one per SNAPSHOT written for them.
function PersonSnapshotLines({ sheetId, person }: { sheetId: string; user: string; person: PersonView }) {
  const lines = (useSnapshotLines(sheetId).data ?? []).filter((l) => l.personId === person.id);
  return (
    <td>
      {lines.map((l, i) => (
        <div key={i} data-testid="person-snapshot-line">
          {l.day} {l.dueTotal}
        </div>
      ))}
    </td>
  );
}

export const contributions = [
  PersonHead.fill({ order: 21, Component: SnapshotLinesHead }),
  PersonCells.fill({ order: 21, Component: PersonSnapshotLines }),
];
