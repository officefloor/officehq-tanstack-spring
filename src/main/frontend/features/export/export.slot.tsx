import { SheetView } from '../../slots/defs/sheetView';
import { usePeople } from '../people/usePeople';
import { useDueTotals } from '../rates/rates.slot';
import { money } from '../rates/useRates';

/** A CSV value: one holding a comma, a quote or a line break is wrapped in double quotes, with any
 *  quote inside doubled. */
function csvValue(value: string): string {
  return /[",\r\n]/.test(value) ? `"${value.replace(/"/g, '""')}"` : value;
}

/**
 * Downloads the people as a CSV file: a header line, then one line per person in list order,
 * retired people included, with the grade in force today, the retired-from date or nothing, and
 * the due-total as the person's row shows it. Lines end with a line feed.
 */
function ExportPeople({ sheetId }: { sheetId: string }) {
  const people = usePeople(sheetId).data ?? [];
  const dueOfPerson = useDueTotals(sheetId);

  const download = () => {
    const lines = [
      'name,grade,retired-from,due-total',
      ...people.map((p) => {
        const due = dueOfPerson(p.id);
        return [p.name, p.grade, p.retiredFrom ?? '', due === null ? 'n/a' : money(due)].map(csvValue).join(',');
      }),
    ];
    const blob = new Blob([lines.map((l) => `${l}\n`).join('')], { type: 'text/csv;charset=utf-8' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = `people-${sheetId}.csv`;
    document.body.appendChild(a);
    a.click();
    a.remove();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  };

  return (
    <p>
      <button type="button" data-testid="export-people" onClick={download}>
        Export people (CSV)
      </button>
    </p>
  );
}

export const contribution = SheetView.fill({ order: 11, Component: ExportPeople });
