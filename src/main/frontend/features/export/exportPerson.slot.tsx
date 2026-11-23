import { useQueryClient, type QueryClient } from '@tanstack/react-query';
import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import type { Person } from '../people/people';

/** The row's cells written to a person's CSV, in this order. */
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

function csvField(v: string): string {
  return /[",\r\n]/.test(v) ? `"${v.replace(/"/g, '""')}"` : v;
}

/** Waits until no query is loading, then for the screen to paint, so the row shows its current figures. */
async function settled(queryClient: QueryClient): Promise<void> {
  const until = Date.now() + 5000;
  while (queryClient.isFetching() > 0 && Date.now() < until) {
    await new Promise((r) => setTimeout(r, 25));
  }
  await new Promise((r) => requestAnimationFrame(() => setTimeout(r, 0)));
}

/** Downloads the person's row as a CSV file: a `cell,value` header, then one line per cell with the value as the row shows it. */
function ExportPersonCell({ person }: { user: string; sheet: string; person: Person }) {
  const queryClient = useQueryClient();
  const download = async (button: HTMLButtonElement) => {
    await settled(queryClient);
    const row = button.closest(`[data-testid="person-row-${person.id}"]`);
    const lines = ['cell,value'];
    for (const cell of CELLS) {
      const value = row?.querySelector(`[data-testid="${cell}"]`)?.textContent ?? '';
      lines.push(`${cell},${csvField(value)}`);
    }
    const url = URL.createObjectURL(new Blob([lines.join('\n') + '\n'], { type: 'text/csv' }));
    const a = document.createElement('a');
    a.href = url;
    a.download = `person-${person.id}.csv`;
    document.body.appendChild(a);
    a.click();
    a.remove();
    setTimeout(() => URL.revokeObjectURL(url), 0);
  };
  return (
    <td>
      <button type="button" data-testid="person-export" onClick={(e) => void download(e.currentTarget)}>
        Export row
      </button>
    </td>
  );
}

export const contributions = [
  PersonColumns.fill({ order: 1000, Component: () => <th /> }),
  PersonCells.fill({ order: 1000, Component: ExportPersonCell }),
];
