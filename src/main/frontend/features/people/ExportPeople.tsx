import { dueTotalOf } from '../claims/dueTotal';
import { useClaims } from '../claims/useClaims';
import { showHundredths, useRates } from '../rates/useRates';
import { useFloor, useLate } from '../settings/useSettings';
import { useSheetToday } from '../sheet/useSheet';
import { gradeOn, usePeople } from './usePeople';

/** One CSV value: wrapped in double quotes (inner quotes doubled) when it holds a comma, quote or line break. */
function csvValue(value: string): string {
  return /[",\r\n]/.test(value) ? `"${value.replace(/"/g, '""')}"` : value;
}

/**
 * Downloads the people as CSV — every person in list order, retired included — with the grade in
 * force on the sheet's today, the retired-from date (or nothing) and the due-total as shown.
 */
export function ExportPeople({ sheetId }: { sheetId: string }) {
  const people = usePeople(sheetId).data ?? [];
  const claims = useClaims(sheetId).data ?? [];
  const rates = useRates(sheetId).data;
  const today = useSheetToday(sheetId);
  const floor = useFloor(sheetId);
  const charges = useLate(sheetId, today);

  const download = () => {
    const lines = [['name', 'grade', 'retired-from', 'due-total']];
    for (const p of people) {
      const due = dueTotalOf(p, claims, rates, today, floor, charges);
      lines.push([p.name, gradeOn(p, today) ?? '', p.retiredFrom ?? '', due === undefined ? 'n/a' : showHundredths(due)]);
    }
    const text = lines.map((l) => l.map(csvValue).join(',') + '\n').join('');
    const url = URL.createObjectURL(new Blob([text], { type: 'text/csv;charset=utf-8' }));
    const a = document.createElement('a');
    a.href = url;
    a.download = `people-${sheetId}.csv`;
    document.body.appendChild(a);
    a.click();
    a.remove();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  };

  return (
    <button type="button" data-testid="export-people" onClick={download}>
      Export CSV
    </button>
  );
}
