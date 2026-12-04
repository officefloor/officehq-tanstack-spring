import { useRef } from 'react';
import { PersonHead, PersonRow } from '../../slots/defs/personRow';

/** The row's cells the export carries, in order. */
const CELLS = [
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

/** A CSV value: one holding a comma, a quote or a line break is wrapped in double quotes, with any
 *  quote inside doubled. */
function csvValue(value: string): string {
  return /[",\r\n]/.test(value) ? `"${value.replace(/"/g, '""')}"` : value;
}

function ExportRowHead() {
  return <th>Row export</th>;
}

/**
 * Downloads the person's row as a CSV file: a header line `cell,value`, then one line per cell in
 * CELLS order, each with the value exactly as the row shows it now (empty when the row does not
 * show that cell, e.g. its column is hidden). Lines end with a line feed.
 */
function PersonExportRow({ sheetId, personId }: { sheetId: string; personId: number }) {
  const ref = useRef<HTMLTableCellElement>(null);

  const download = () => {
    const row = ref.current?.closest('tr');
    const lines = [
      'cell,value',
      ...CELLS.map((id) => {
        const el = row?.querySelector(`[data-testid="${id}"]`);
        return `${id},${csvValue(el?.textContent ?? '')}`;
      }),
    ];
    const blob = new Blob([lines.map((l) => `${l}\n`).join('')], { type: 'text/csv;charset=utf-8' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = `person-${sheetId}-${personId}.csv`;
    document.body.appendChild(a);
    a.click();
    a.remove();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  };

  return (
    <td ref={ref}>
      <button type="button" data-testid="person-export" onClick={download}>
        Export row (CSV)
      </button>
    </td>
  );
}

export const contributions = [
  PersonHead.fill({ order: 31.5, Component: ExportRowHead }),
  PersonRow.fill({ order: 31.5, Component: PersonExportRow }),
];
