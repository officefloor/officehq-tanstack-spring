import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { PersonCells, PersonHead } from '../../slots/defs/personRow';
import { gradeOn, peopleKey, type PersonView } from '../people/usePeople';
import { csvValue } from '../people/export.slot';
import { claimsKey, isBound, type ClaimView } from '../claims/useClaims';
import { claimDue, lateOf, ratesKey, type RateView } from '../rates/useRates';
import { settingsKey, type SettingsView } from '../access/useAccess';
import type { SheetView } from '../sheet/useSheet';

/**
 * A person's statement as CSV: a header, then one line per claim of theirs bound by their last statement,
 * oldest first, with the bound figure as the claim's row shows it. Quoted and ended like the people export.
 */
export function statementCsv(
  person: PersonView,
  claims: ClaimView[],
  rates: RateView[] | undefined,
  today: string,
  settings: SettingsView | undefined,
): string {
  const late = lateOf(settings, today);
  const lines = [['number', 'date', 'amount', 'figure', 'status']];
  // The sheet lists claims newest first; the file has them oldest first.
  const bound = claims.filter((c) => c.personId === person.id && isBound(c)).reverse();
  for (const c of bound) {
    lines.push([
      c.number ?? '',
      c.date,
      c.amount,
      claimDue(c, rates, gradeOn(person, c.date), settings?.floor, late),
      c.status,
    ]);
  }
  return lines.map((l) => l.map(csvValue).join(',') + '\n').join('');
}

function ExportStatementHead() {
  return <th>Statement file</th>;
}

// A button that downloads the person's statement as a CSV file. The sheet is re-read from the store
// first, so the file holds what the screen shows once it is up to date.
function PersonExportStatement({ sheetId, person }: { sheetId: string; user: string; person: PersonView }) {
  const queryClient = useQueryClient();
  const [busy, setBusy] = useState(false);

  const exportCsv = async () => {
    setBusy(true);
    try {
      await queryClient.refetchQueries({ queryKey: ['sheet', sheetId], type: 'active' });
      const fresh =
        queryClient.getQueryData<PersonView[]>(peopleKey(sheetId))?.find((p) => p.id === person.id) ?? person;
      const csv = statementCsv(
        fresh,
        queryClient.getQueryData<ClaimView[]>(claimsKey(sheetId)) ?? [],
        queryClient.getQueryData<RateView[]>(ratesKey(sheetId)),
        queryClient.getQueryData<SheetView>(['sheet', sheetId])?.today ?? '',
        queryClient.getQueryData<SettingsView>(settingsKey(sheetId)),
      );
      const url = URL.createObjectURL(new Blob([csv], { type: 'text/csv;charset=utf-8' }));
      const a = document.createElement('a');
      a.href = url;
      a.download = `statement-${sheetId}-${person.id}.csv`;
      document.body.appendChild(a);
      a.click();
      a.remove();
      setTimeout(() => URL.revokeObjectURL(url), 10_000);
    } finally {
      setBusy(false);
    }
  };

  return (
    <td>
      <button type="button" data-testid="person-export-statement" disabled={busy} onClick={() => void exportCsv()}>
        Export statement (CSV)
      </button>
    </td>
  );
}

export const contributions = [
  PersonHead.fill({ order: 31, Component: ExportStatementHead }),
  PersonCells.fill({ order: 31, Component: PersonExportStatement }),
];
