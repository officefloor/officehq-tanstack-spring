import { useFigure } from '../locale/useLocale';
import { useClaims } from '../claims/useClaims';
import { usePeople } from '../people/usePeople';
import { showHundredths, useRates } from '../rates/useRates';
import { useFloor, useLate, useSettings } from '../settings/useSettings';
import { useSheet } from '../sheet/useSheet';
import { personPeriodCarried, personPeriodDue, usePeriods } from './usePeriods';

/** One CSV value: wrapped in double quotes (inner quotes doubled) when it holds a comma, quote or line break. */
function csvValue(value: string): string {
  return /[",\r\n]/.test(value) ? `"${value.replace(/"/g, '""')}"` : value;
}

/**
 * Downloads the period figures as CSV — one line per person and period, people in list order and
 * periods in the order added — with the figure (due-total) and carried amount as the person's row
 * shows them.
 */
export function ExportPeriods({ sheetId }: { sheetId: string }) {
  const fig = useFigure();
  const peopleQuery = usePeople(sheetId);
  const claimsQuery = useClaims(sheetId);
  const ratesQuery = useRates(sheetId);
  const periodsQuery = usePeriods(sheetId);
  const sheetQuery = useSheet(sheetId);
  const settingsQuery = useSettings(sheetId);
  const people = peopleQuery.data ?? [];
  const claims = claimsQuery.data ?? [];
  const rates = ratesQuery.data;
  const periods = periodsQuery.data ?? [];
  const today = sheetQuery.data?.today;
  // Not until every read it uses has (re)loaded, so the export holds the figures the screen reads now.
  const ready = [peopleQuery, claimsQuery, ratesQuery, periodsQuery, sheetQuery, settingsQuery].every((q) => q.isSuccess && !q.isFetching);
  const floor = useFloor(sheetId);
  const late = useLate(sheetId, today);

  const download = () => {
    const lines = [['person', 'period', 'figure', 'carried']];
    for (const person of people) {
      for (const p of periods) {
        lines.push([
          person.name,
          p.name,
          fig(showHundredths(personPeriodDue(p, person, claims, rates, floor, late))),
          fig(showHundredths(personPeriodCarried(p, periods, person, claims, rates, floor, late))),
        ]);
      }
    }
    const text = lines.map((l) => l.map(csvValue).join(',') + '\n').join('');
    const url = URL.createObjectURL(new Blob([text], { type: 'text/csv;charset=utf-8' }));
    const a = document.createElement('a');
    a.href = url;
    a.download = `periods-${sheetId}.csv`;
    document.body.appendChild(a);
    a.click();
    a.remove();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  };

  return (
    <button type="button" data-testid="export-periods" disabled={!ready} onClick={download}>
      Export period figures CSV
    </button>
  );
}
