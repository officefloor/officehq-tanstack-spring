import { useRef } from 'react';
import { PeopleHead, PersonCells } from '../../slots/defs/personRow';
import { csvValue } from './export.slot';

/** The cells of a person's row that the row export carries, in the file's order. */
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

function ExportRowHead() {
  return <th />;
}

// Downloads the person's row as a CSV file: a header line "cell,value", then one line per cell with the value exactly
// as the row shows it at the moment of the press (blank when the row does not show that cell).
function ExportRow({ sheet, personId }: { sheet: string; personId: number }) {
  const ref = useRef<HTMLTableCellElement>(null);

  const download = () => {
    const row = ref.current?.closest('tr');
    const lines = ['cell,value'];
    for (const cell of CELLS) {
      const el = row?.querySelector(`[data-testid="${cell}"]`);
      lines.push([cell, (el?.textContent ?? '').trim()].map(csvValue).join(','));
    }
    const blob = new Blob([lines.map((l) => l + '\n').join('')], { type: 'text/csv;charset=utf-8' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = `person-${sheet}-${personId}.csv`;
    document.body.appendChild(a);
    a.click();
    a.remove();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  };

  return (
    <td ref={ref}>
      <button type="button" data-testid="person-export" onClick={download}>
        Export (CSV)
      </button>
    </td>
  );
}

export const contributions = [
  PeopleHead.fill({ order: 41, Component: ExportRowHead }),
  PersonCells.fill({ order: 41, Component: ExportRow }),
];
