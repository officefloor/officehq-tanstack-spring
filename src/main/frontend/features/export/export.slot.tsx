import { SheetMain } from '../../slots/defs/sheetMain';
import { useClaims } from '../claims/claims';
import { gradeOn, usePeople } from '../people/people';
import { showDue, useCap, useFloor, useRateOn } from '../rates/rates';
import { personDue } from '../rates/rates.slot';
import { useSheetToday } from '../sheet/sheetToday';
import { useLate } from '../terms/terms';

/** A CSV field: wrapped in double quotes (inner quotes doubled) when it holds a comma, a quote or a line break. */
export function csvField(value: string): string {
  return /[",\r\n]/.test(value) ? `"${value.replace(/"/g, '""')}"` : value;
}

/** Lines of fields as CSV, each line ending with a line feed. */
export function toCsv(rows: string[][]): string {
  return rows.map((r) => r.map(csvField).join(',') + '\n').join('');
}

/**
 * Downloads the sheet's people as CSV: name, the grade in force on the sheet's today, the
 * retired-from date (blank when not retired) and the due-total as the list shows it — every
 * person in list order, retired people included.
 */
function ExportPeople({ sheetId, user }: { sheetId: string; user: string }) {
  const people = usePeople(sheetId);
  const claims = useClaims(sheetId);
  const rate = useRateOn(sheetId);
  const today = useSheetToday(sheetId, user);
  const floor = useFloor(sheetId);
  const late = useLate(sheetId, user);
  const cap = useCap(sheetId);

  const download = () => {
    const rows = [['name', 'grade', 'retired-from', 'due-total']];
    for (const p of people.data ?? []) {
      rows.push([
        p.name,
        today ? gradeOn(p, today) : p.grade,
        p.retiredFrom ?? '',
        showDue(personDue(p, claims.data ?? [], rate, today, floor, late, cap)),
      ]);
    }
    const blob = new Blob([toCsv(rows)], { type: 'text/csv;charset=utf-8' });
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
    <section data-testid="export-panel">
      <button type="button" data-testid="export-people" onClick={download} disabled={!people.data}>
        Export people (CSV)
      </button>
    </section>
  );
}

export const contribution = SheetMain.fill({ order: 11, Component: ExportPeople });
