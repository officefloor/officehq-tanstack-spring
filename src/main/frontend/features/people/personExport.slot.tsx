import { useRef } from 'react';
import { PersonCells, PersonHead } from '../../slots/defs/personRow';
import type { PersonView } from './usePeople';
import { csvValue } from './export.slot';

/** The row's cells that go into a person's export, in file order. */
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

/** A person's row as CSV: a `cell,value` header, then one line per cell with its value as the row shows it ('' when not shown). */
export function personRowCsv(row: Element): string {
  const lines = [['cell', 'value']];
  for (const cell of PERSON_EXPORT_CELLS) {
    const el = row.querySelector(`[data-testid="${cell}"]`);
    lines.push([cell, el?.textContent ?? '']);
  }
  return lines.map((l) => l.map(csvValue).join(',') + '\n').join('');
}

function ExportHead() {
  return <th />;
}

// A button on a person's row that downloads the row, as shown, as a CSV file.
function PersonExport({ person }: { sheetId: string; user: string; person: PersonView }) {
  const ref = useRef<HTMLTableCellElement>(null);

  const exportRow = () => {
    const row = ref.current?.closest('tr');
    if (!row) return;
    const url = URL.createObjectURL(new Blob([personRowCsv(row)], { type: 'text/csv;charset=utf-8' }));
    const a = document.createElement('a');
    a.href = url;
    a.download = `person-${person.id}.csv`;
    document.body.appendChild(a);
    a.click();
    a.remove();
    setTimeout(() => URL.revokeObjectURL(url), 10_000);
  };

  return (
    <td ref={ref}>
      <button type="button" data-testid="person-export" onClick={exportRow}>
        Export CSV
      </button>
    </td>
  );
}

export const contributions = [
  PersonHead.fill({ order: 61, Component: ExportHead }),
  PersonCells.fill({ order: 61, Component: PersonExport }),
];
