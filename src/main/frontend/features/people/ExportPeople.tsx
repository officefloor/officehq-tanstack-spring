import { dueTotalOf } from '../claims/dueTotal';
import { useClaims } from '../claims/useClaims';
import { showHundredths, useRates } from '../rates/useRates';
import { useFloor, useLate, useSettings } from '../settings/useSettings';
import { useSheet } from '../sheet/useSheet';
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
  const peopleQuery = usePeople(sheetId);
  const claimsQuery = useClaims(sheetId);
  const ratesQuery = useRates(sheetId);
  const sheetQuery = useSheet(sheetId);
  const settingsQuery = useSettings(sheetId);
  const people = peopleQuery.data ?? [];
  const claims = claimsQuery.data ?? [];
  const rates = ratesQuery.data;
  const today = sheetQuery.data?.today;
  // Not until every read it uses has (re)loaded — e.g. as of a newly set date — so the export
  // always holds the figures the screen reads now.
  const ready = [peopleQuery, claimsQuery, ratesQuery, sheetQuery, settingsQuery].every((q) => q.isSuccess && !q.isFetching);
  const floor = useFloor(sheetId);
  const charges = useLate(sheetId, today);

  const download = () => {
    const lines = [['name', 'grade', 'retired-from', 'due-total']];
    for (const p of people) {
      const due = dueTotalOf(p, claims, rates, today, floor, charges, people);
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
    <button type="button" data-testid="export-people" disabled={!ready} onClick={download}>
      Export CSV
    </button>
  );
}
