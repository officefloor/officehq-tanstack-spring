import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { SheetBody } from '../../slots/defs/sheetBody';
import { gradeOn, peopleKey, type PersonView } from '../people/usePeople';
import { csvValue } from '../people/export.slot';
import { claimsKey, type ClaimView } from './useClaims';
import { claimDue, lateOf, ratesKey, type RateView } from '../rates/useRates';
import { settingsKey, type SettingsView } from '../access/useAccess';
import { periodOf, periodsKey, type PeriodView } from '../periods/usePeriods';
import type { SheetView } from '../sheet/useSheet';

/**
 * The claims as CSV: a header, then one line per claim — people in list order (retired too), each
 * person's claims oldest first — with each figure as the claim's row shows it. Quoted and ended
 * like the people export.
 */
export function claimsCsv(
  people: PersonView[],
  claims: ClaimView[],
  rates: RateView[] | undefined,
  periods: PeriodView[] | undefined,
  today: string,
  settings: SettingsView | undefined,
): string {
  const late = lateOf(settings, today);
  const lines = [['person', 'number', 'date', 'amount', 'due', 'status', 'period']];
  for (const p of people) {
    // The sheet lists claims newest first; the file has them oldest first.
    const mine = claims.filter((c) => c.personId === p.id).reverse();
    for (const c of mine) {
      lines.push([
        p.name,
        c.number == null ? '' : String(c.number),
        c.date,
        c.amount,
        claimDue(c, rates, gradeOn(p, c.date), settings?.floor, late),
        c.status,
        periodOf(periods, c.dueBy)?.name ?? '',
      ]);
    }
  }
  return lines.map((l) => l.map(csvValue).join(',') + '\n').join('');
}

// A button that downloads the claims as a CSV file. The sheet is re-read from the store first, so
// the file holds what the screen shows once it is up to date.
function ExportClaims({ sheetId }: { sheetId: string; user: string }) {
  const queryClient = useQueryClient();
  const [busy, setBusy] = useState(false);

  const exportCsv = async () => {
    setBusy(true);
    try {
      await queryClient.refetchQueries({ queryKey: ['sheet', sheetId], type: 'active' });
      const csv = claimsCsv(
        queryClient.getQueryData<PersonView[]>(peopleKey(sheetId)) ?? [],
        queryClient.getQueryData<ClaimView[]>(claimsKey(sheetId)) ?? [],
        queryClient.getQueryData<RateView[]>(ratesKey(sheetId)),
        queryClient.getQueryData<PeriodView[]>(periodsKey(sheetId)),
        queryClient.getQueryData<SheetView>(['sheet', sheetId])?.today ?? '',
        queryClient.getQueryData<SettingsView>(settingsKey(sheetId)),
      );
      const url = URL.createObjectURL(new Blob([csv], { type: 'text/csv;charset=utf-8' }));
      const a = document.createElement('a');
      a.href = url;
      a.download = `claims-${sheetId}.csv`;
      document.body.appendChild(a);
      a.click();
      a.remove();
      setTimeout(() => URL.revokeObjectURL(url), 10_000);
    } finally {
      setBusy(false);
    }
  };

  return (
    <section data-testid="export-claims-panel">
      <button type="button" data-testid="export-claims" disabled={busy} onClick={() => void exportCsv()}>
        Export claims (CSV)
      </button>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 11.1, Component: ExportClaims });
