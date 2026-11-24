import { PeopleHead, PersonRow } from '../../slots/defs/personRow';
import type { Person } from '../people/people';
import { saveCsv, toCsv } from '../export/export.slot';

/** The row's cells exported, in this order, each with the value the row shows. */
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

function PersonExportHead() {
  return <th>Export</th>;
}

/**
 * Downloads this person's row as CSV: a header line `cell,value`, then one line per cell with the
 * value exactly as the row shows it at the moment of the press.
 */
function PersonExport({ sheetId, person }: { sheetId: string; user: string; person: Person }) {
  const download = (button: HTMLElement) => {
    const row = button.closest(`[data-testid="person-row-${person.id}"]`);
    const rows = [['cell', 'value']];
    for (const id of CELLS) {
      const el = row?.querySelector(`[data-testid="${id}"]`);
      rows.push([id, (el?.textContent ?? '').trim()]);
    }
    saveCsv(toCsv(rows), `person-${sheetId}-${person.id}.csv`);
  };
  return (
    <td>
      <button type="button" data-testid="person-export" onClick={(e) => download(e.currentTarget)}>
        Export (CSV)
      </button>
    </td>
  );
}

export const contributions = [
  PeopleHead.fill({ order: 90, Component: PersonExportHead }),
  PersonRow.fill({ order: 90, Component: PersonExport }),
];
