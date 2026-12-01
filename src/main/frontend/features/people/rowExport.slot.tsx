import { PersonRow } from '../../slots/defs/personRow';
import { csvField } from './export.slot';

/** The cells of a person's row that the row export writes, in order. */
const EXPORTED_CELLS = [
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

/** The row as CSV: a header line `cell,value`, then one line per exported cell with its value as
 *  the row shows it (blank when the row does not show that cell). Every line ends with a line feed. */
export function personRowCsv(valueOf: (cell: string) => string): string {
  const lines = [['cell', 'value'], ...EXPORTED_CELLS.map((c) => [c, valueOf(c)])];
  return lines.map((l) => l.map(csvField).join(',') + '\n').join('');
}

/** The button that downloads the person's row as a CSV file, read from the row as it is shown. */
function PersonRowExport({ sheet, personId }: { sheet: string; personId: number }) {
  const download = (button: HTMLElement) => {
    const row = button.closest(`[data-testid="person-row-${personId}"]`);
    if (!row) return;
    const valueOf = (cell: string) => row.querySelector(`[data-testid="${cell}"]`)?.textContent ?? '';
    const csv = personRowCsv(valueOf);
    const url = URL.createObjectURL(new Blob([csv], { type: 'text/csv;charset=utf-8' }));
    const a = document.createElement('a');
    a.href = url;
    a.download = `person-${sheet}-${personId}.csv`;
    document.body.appendChild(a);
    a.click();
    a.remove();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  };
  return (
    <td>
      <button type="button" data-testid="person-export" onClick={(e) => download(e.currentTarget)}>
        Export row (CSV)
      </button>
    </td>
  );
}

export const contribution = PersonRow.fill({ order: 61, Component: PersonRowExport });
