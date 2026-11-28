import type { MouseEvent } from 'react';
import { PersonColumnHeads, PersonColumns } from '../../slots/defs/personColumns';
import type { Person } from '../people/people';
import { useCurrentSheet } from '../session/session';
import { csvValue, saveFile } from './exportPeople.slot';

// Person export: a button on each person's row downloads that row as a CSV file — a header line
// `cell,value`, then one line per cell below, in this order, each with the value exactly as the row
// shows it (a column switched off on this screen shows nothing, so its value is empty).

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

/** The row's cells as CSV, read from the person's row element as shown. */
export function personRowCsv(row: Element): string {
  const lines = [['cell', 'value']];
  for (const cell of CELLS) {
    const el = row.querySelector(`[data-testid="${cell}"]`);
    lines.push([cell, (el?.textContent ?? '').trim()]);
  }
  return lines.map((l) => l.map(csvValue).join(',') + '\n').join('');
}

function ExportPersonHead() {
  return <th />;
}

function ExportPersonCell({ person }: { person: Person }) {
  const [sheet] = useCurrentSheet();
  const onClick = (e: MouseEvent<HTMLButtonElement>) => {
    const row = e.currentTarget.closest(`[data-testid="person-row-${person.id}"]`);
    if (!row) return;
    saveFile(`person-${sheet}-${person.id}.csv`, personRowCsv(row));
  };
  return (
    <td>
      <button type="button" data-testid="person-export" onClick={onClick}>
        Export (CSV)
      </button>
    </td>
  );
}

export const contributions = [
  PersonColumnHeads.fill({ order: 59, Component: ExportPersonHead }),
  PersonColumns.fill({ order: 59, Component: ExportPersonCell }),
];
