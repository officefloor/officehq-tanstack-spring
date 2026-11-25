import { gradeOn, usePeople } from '../people/usePeople';
import { periodOf, usePeriods } from '../periods/usePeriods';
import { rateForClaim, useRates } from '../rates/useRates';
import { useFloor, useLate, useSettings } from '../settings/useSettings';
import { useSheet } from '../sheet/useSheet';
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
  const peopleQuery = usePeople(sheetId);
  const claimsQuery = useClaims(sheetId);
  const ratesQuery = useRates(sheetId);
  const periodsQuery = usePeriods(sheetId);
  const sheetQuery = useSheet(sheetId);
  const settingsQuery = useSettings(sheetId);
  const people = peopleQuery.data ?? [];
  const claims = claimsQuery.data ?? [];
  const rates = ratesQuery.data;
  const periods = periodsQuery.data;
  const today = sheetQuery.data?.today;
  // Not until every read it uses has (re)loaded — e.g. as of a newly set date — so the export
  // always holds the figures the screen reads now.
  const ready = [peopleQuery, claimsQuery, ratesQuery, periodsQuery, sheetQuery, settingsQuery].every((q) => q.isSuccess && !q.isFetching);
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
    <button type="button" data-testid="export-claims" disabled={!ready} onClick={download}>
      Export claims CSV
    </button>
  );
}
