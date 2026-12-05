import { useRef, useState } from 'react';
import { PersonColumnCells, PersonColumnHeads } from '../../slots/defs/personColumns';
import type { Person } from '../people/peopleQuery';
import { csvField, download } from './csv';

/** The cells a person's export holds, in order. */
export const PERSON_EXPORT_CELLS = [
  'person-name',
  'person-grade',
  'person-claimed',
  'person-due-total',
  'person-statement-count',
  'person-overdue-total',
  'person-hold',
  'person-retired',
  'person-aliases',
  'person-score',
] as const;

// Cells that may legitimately show nothing; every other cell that is on the row and still blank
// is a figure whose data is loading, so the export waits for it (briefly) before reading the row.
const MAY_BE_BLANK = new Set<string>(['person-aliases']);

function cellsOf(row: Element): Array<[string, Element | null]> {
  return PERSON_EXPORT_CELLS.map((id) => [id, row.querySelector(`[data-testid="${id}"]`)]);
}

function stillLoading(row: Element): boolean {
  return cellsOf(row).some(([id, el]) => el !== null && !MAY_BE_BLANK.has(id) && (el.textContent ?? '').trim() === '');
}

/** The row as CSV: a header line `cell,value`, then a line per cell with the value the row shows
 *  (blank for a column that is hidden). Every line ends with a line feed. */
export function personRowCsv(row: Element): string {
  const lines = [['cell', 'value'], ...cellsOf(row).map(([id, el]) => [id, (el?.textContent ?? '').trim()])];
  return lines.map((l) => l.map(csvField).join(',') + '\n').join('');
}

// The "Export" column of the people table: a button that downloads the person's row as a CSV file.
function ExportPersonCell({ person, sheetId }: { person: Person; sheetId: string; user: string }) {
  const cell = useRef<HTMLTableCellElement>(null);
  const [busy, setBusy] = useState(false);
  return (
    <td ref={cell}>
      <button
        type="button"
        data-testid="person-export"
        disabled={busy}
        onClick={async () => {
          const row = cell.current?.closest('tr');
          if (!row) return;
          setBusy(true);
          try {
            const until = Date.now() + 3000;
            while (stillLoading(row) && Date.now() < until) {
              await new Promise((r) => setTimeout(r, 50));
            }
            download(`person-${sheetId}-${person.id}.csv`, personRowCsv(row));
          } finally {
            setBusy(false);
          }
        }}
      >
        Export
      </button>
    </td>
  );
}

export const contributions = [
  PersonColumnHeads.fill({ order: 70, Component: () => <th>Export</th> }),
  PersonColumnCells.fill({ order: 70, Component: ExportPersonCell }),
];
