import { isBound, useClaims } from '../claims/useClaims';
import type { Person } from '../people/usePeople';

/** One CSV value: wrapped in double quotes (inner quotes doubled) when it holds a comma, quote or line break. */
function csvValue(value: string): string {
  return /[",\r\n]/.test(value) ? `"${value.replace(/"/g, '""')}"` : value;
}

/**
 * Downloads the person's statement as CSV: a header line, then one line per claim of theirs bound
 * by their last statement, oldest first, with its number, date, amount, the bound figure as the
 * claim shows it (its settled figure once settled, else the figure the statement bound; n/a for
 * none) and its status.
 */
export function ExportStatement({ sheetId, person }: { sheetId: string; person: Person }) {
  const claimsQuery = useClaims(sheetId);
  // Not until the claims have (re)loaded, so the export holds what the screen reads now.
  const ready = claimsQuery.isSuccess && !claimsQuery.isFetching;

  const download = () => {
    const lines = [['number', 'date', 'amount', 'figure', 'status']];
    // The claims are listed newest first; the statement runs oldest first.
    const bound = (claimsQuery.data ?? []).filter((c) => c.personId === person.id && isBound(c)).reverse();
    for (const c of bound) {
      lines.push([
        c.number ?? '',
        c.date,
        c.amount,
        c.settledDue ?? c.statedDue ?? 'n/a',
        c.status,
      ]);
    }
    const text = lines.map((l) => l.map(csvValue).join(',') + '\n').join('');
    const url = URL.createObjectURL(new Blob([text], { type: 'text/csv;charset=utf-8' }));
    const a = document.createElement('a');
    a.href = url;
    a.download = `statement-${sheetId}-${person.id}.csv`;
    document.body.appendChild(a);
    a.click();
    a.remove();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  };

  return (
    <button type="button" data-testid="person-export-statement" disabled={!ready} onClick={download}>
      Export statement CSV
    </button>
  );
}
