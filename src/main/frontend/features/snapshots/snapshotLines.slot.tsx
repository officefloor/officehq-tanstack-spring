import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import { sheetKey } from '../session/session';
import type { Person } from '../people/people';

/**
 * Query key for everyone's snapshot lines; under sheetKey, so a re-load (and a change of the
 * sheet's today, which writes them) re-reads it.
 */
export const snapshotLinesKey = (sheet: string) => [...sheetKey(sheet), 'snapshot-lines'] as const;

/** Each person's snapshot lines (`<the day being left> <due-total>`), oldest first, by person id. */
function useSnapshotLines(sheet: string) {
  return useQuery({
    queryKey: snapshotLinesKey(sheet),
    queryFn: () => getJson<Record<string, string[]>>(`/api/sheets/${encodeURIComponent(sheet)}/snapshot-lines`),
  });
}

/** A person's snapshot lines: one per SNAPSHOT written for them, oldest first. */
function SnapshotLinesCell({ sheet, person }: { user: string; sheet: string; person: Person }) {
  const lines = useSnapshotLines(sheet).data?.[person.id] ?? [];
  return (
    <td>
      {lines.map((line, i) => (
        <div key={i} data-testid="person-snapshot-line">
          {line}
        </div>
      ))}
    </td>
  );
}

export const contributions = [
  PersonColumns.fill({ order: 15.1, Component: () => <th>Snapshots</th> }),
  PersonCells.fill({ order: 15.1, Component: SnapshotLinesCell }),
];
