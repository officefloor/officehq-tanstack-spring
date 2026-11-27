import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { SheetBody } from '../../slots/defs/sheetBody';
import { csvValue } from '../people/export.slot';
import { peopleKey, type PersonView } from '../people/usePeople';
import { claimsKey, type ClaimView } from '../claims/useClaims';
import { lateOf, ratesKey, type RateView } from '../rates/useRates';
import { settingsKey, type SettingsView } from '../access/useAccess';
import type { SheetView } from '../sheet/useSheet';
import { periodsKey, personPeriodCarried, personPeriodDueTotal, type PeriodView } from './usePeriods';

/**
 * The period figures as CSV: a header, then one line per person and period — people (retired too) in list
 * order, each person's periods in the order they were added (by id) — with the figure (the due-total) and the
 * carried figure as the person's row shows them. Quoted and ended like the people export.
 */
export function periodsCsv(
  periods: PeriodView[],
  people: PersonView[],
  claims: ClaimView[],
  rates: RateView[] | undefined,
  today: string,
  settings: SettingsView | undefined,
): string {
  const late = lateOf(settings, today);
  const floor = settings?.floor;
  const added = [...periods].sort((a, b) => a.id - b.id);
  const lines = [['person', 'period', 'figure', 'carried']];
  for (const person of people) {
    for (const p of added) {
      lines.push([
        person.name,
        p.name,
        personPeriodDueTotal(p, person, people, claims, rates, floor, late),
        personPeriodCarried(p, periods, person, claims, rates, floor, late),
      ]);
    }
  }
  return lines.map((l) => l.map(csvValue).join(',') + '\n').join('');
}

// A button that downloads the period figures as a CSV file. The sheet is re-read from the store first, so
// the file holds what the screen shows once it is up to date.
function ExportPeriods({ sheetId }: { sheetId: string; user: string }) {
  const queryClient = useQueryClient();
  const [busy, setBusy] = useState(false);

  const exportCsv = async () => {
    setBusy(true);
    try {
      await queryClient.refetchQueries({ queryKey: ['sheet', sheetId], type: 'active' });
      const csv = periodsCsv(
        queryClient.getQueryData<PeriodView[]>(periodsKey(sheetId)) ?? [],
        queryClient.getQueryData<PersonView[]>(peopleKey(sheetId)) ?? [],
        queryClient.getQueryData<ClaimView[]>(claimsKey(sheetId)) ?? [],
        queryClient.getQueryData<RateView[]>(ratesKey(sheetId)),
        queryClient.getQueryData<SheetView>(['sheet', sheetId])?.today ?? '',
        queryClient.getQueryData<SettingsView>(settingsKey(sheetId)),
      );
      const url = URL.createObjectURL(new Blob([csv], { type: 'text/csv;charset=utf-8' }));
      const a = document.createElement('a');
      a.href = url;
      a.download = `periods-${sheetId}.csv`;
      document.body.appendChild(a);
      a.click();
      a.remove();
      setTimeout(() => URL.revokeObjectURL(url), 10_000);
    } finally {
      setBusy(false);
    }
  };

  return (
    <section data-testid="export-periods-panel">
      <button type="button" data-testid="export-periods" disabled={busy} onClick={() => void exportCsv()}>
        Export period figures (CSV)
      </button>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 7.05, Component: ExportPeriods });
