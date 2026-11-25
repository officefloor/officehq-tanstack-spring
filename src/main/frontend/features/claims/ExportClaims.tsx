import { gradeOn, usePeople } from '../people/usePeople';
import { periodOf, usePeriods } from '../periods/usePeriods';
import { rateForClaim, useRates } from '../rates/useRates';
import { useFloor, useLate } from '../settings/useSettings';
import { useSheetToday } from '../sheet/useSheet';
import { shownDue } from './ClaimRow';
import { useClaims } from './useClaims';

/** One CSV value: wrapped in double quotes (inner quotes doubled) when it holds a comma, quote or line break. */
function csvValue(value: string): string {
  return /[",\r\n]/.test(value) ? `"${value.replace(/"/g, '""')}"` : value;
}

/**
 * Downloads the claims as CSV — people in list order (retired included, shown or not), each
 * person's claims oldest first — with the number, date, amount, due, status and period as the
 * claim's row shows them.
 */
export function ExportClaims({ sheetId }: { sheetId: string }) {
  const people = usePeople(sheetId).data ?? [];
  const claims = useClaims(sheetId).data ?? [];
  const rates = useRates(sheetId).data;
  const periods = usePeriods(sheetId).data;
  const today = useSheetToday(sheetId);
  const floor = useFloor(sheetId);
  const charges = useLate(sheetId, today);

  const download = () => {
    const lines = [['person', 'number', 'date', 'amount', 'due', 'status', 'period']];
    for (const p of people) {
      // The claims are listed newest first; the export runs oldest first.
      const own = claims.filter((c) => c.personId === p.id).reverse();
      for (const c of own) {
        lines.push([
          p.name,
          c.number == null ? '' : String(c.number),
          c.date,
          c.amount,
          shownDue(c, rateForClaim(rates, gradeOn(p, c.date), c.date, c.addedSeq), floor, charges),
          c.status,
          periodOf(periods, c.dueBy)?.name ?? '',
        ]);
      }
    }
    const text = lines.map((l) => l.map(csvValue).join(',') + '\n').join('');
    const url = URL.createObjectURL(new Blob([text], { type: 'text/csv;charset=utf-8' }));
    const a = document.createElement('a');
    a.href = url;
    a.download = `claims-${sheetId}.csv`;
    document.body.appendChild(a);
    a.click();
    a.remove();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  };

  return (
    <button type="button" data-testid="export-claims" onClick={download}>
      Export claims CSV
    </button>
  );
}
