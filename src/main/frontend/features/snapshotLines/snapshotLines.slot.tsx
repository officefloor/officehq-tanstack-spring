import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { PersonCells, PersonHead } from '../../slots/defs/personRow';
import { SheetBody } from '../../slots/defs/sheetBody';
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

/** One compared line: the person and their due-total at each of the two dates, already trimmed in `text`. */
type CompareLine = { personId: number; name: string; then: string; now: string; text: string };

// Compare two snapshot dates: per person in list order, "<name> <then> <now>" — the due-total of the
// SNAPSHOT written when today left the from-date, and the same for the to-date (or now when it is blank).
function SnapshotCompare({ sheetId }: { sheetId: string; user: string }) {
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [result, setResult] = useState<CompareLine[]>([]);
  const [failed, setFailed] = useState(false);

  const compare = async () => {
    setResult([]);
    setFailed(false);
    const q = new URLSearchParams({ from: from.trim(), to: to.trim() });
    try {
      setResult(await getJson<CompareLine[]>(`/api/sheets/${encodeURIComponent(sheetId)}/snapshot-lines/compare?${q}`));
    } catch {
      setFailed(true);
    }
  };

  return (
    <section data-testid="snapshot-compare-panel">
      <h2>Compare snapshots</h2>
      <form
        onSubmit={(e) => {
          e.preventDefault();
          void compare();
        }}
      >
        <label>
          From <input type="text" data-testid="snapshot-from" value={from} onChange={(e) => setFrom(e.target.value)} />
        </label>{' '}
        <label>
          To <input type="text" data-testid="snapshot-to" value={to} onChange={(e) => setTo(e.target.value)} />
        </label>{' '}
        <button type="submit" data-testid="snapshot-compare">
          Compare
        </button>
        {failed && (
          <span role="alert" data-testid="snapshot-compare-error">
            {' '}The snapshots could not be compared: the dates must be YYYY-MM-DD.
          </span>
        )}
      </form>
      <ul>
        {result.map((l) => (
          <li key={l.personId} data-testid="snapshot-line">
            {l.text}
          </li>
        ))}
      </ul>
    </section>
  );
}

export const contributions = [
  SheetBody.fill({ order: 7.7, Component: SnapshotCompare }),
  PersonHead.fill({ order: 21, Component: SnapshotLinesHead }),
  PersonCells.fill({ order: 21, Component: PersonSnapshotLines }),
];
