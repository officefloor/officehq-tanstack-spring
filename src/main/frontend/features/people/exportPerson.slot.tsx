import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import type { Person } from './usePeople';

/** The cells a person's export holds, in the order it lists them. */
const EXPORTED = [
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
];

/** One CSV value: wrapped in double quotes (inner quotes doubled) when it holds a comma, quote or line break. */
function csvValue(value: string): string {
  return /[",\r\n]/.test(value) ? `"${value.replace(/"/g, '""')}"` : value;
}

/**
 * Downloads the person's row as CSV: a header line `cell,value`, then one line per exported cell
 * with the value exactly as the row shows it now (a column hidden from the row exports blank).
 */
function PersonExport({ sheetId, person }: { sheetId: string; user: string; person: Person }) {
  const download = (button: HTMLButtonElement) => {
    const row = button.closest('tr');
    const lines = [['cell', 'value']];
    for (const id of EXPORTED) {
      const cell = row?.querySelector(`[data-testid="${id}"]`);
      lines.push([id, cell?.textContent ?? '']);
    }
    const text = lines.map((l) => l.map(csvValue).join(',') + '\n').join('');
    const url = URL.createObjectURL(new Blob([text], { type: 'text/csv;charset=utf-8' }));
    const a = document.createElement('a');
    a.href = url;
    a.download = `person-${sheetId}-${person.id}.csv`;
    document.body.appendChild(a);
    a.click();
    a.remove();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  };

  return (
    <td>
      <button type="button" data-testid="person-export" onClick={(e) => download(e.currentTarget)}>
        Export CSV
      </button>
    </td>
  );
}

export const contributions = [
  PersonColumns.fill({ order: 90, Component: () => <th>Export</th> }),
  PersonCells.fill({ order: 90, Component: PersonExport }),
];
