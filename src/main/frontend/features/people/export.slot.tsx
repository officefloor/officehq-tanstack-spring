import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { SheetBody } from '../../slots/defs/sheetBody';
import { peopleKey, type PersonView } from './usePeople';
import { claimsKey, type ClaimView } from '../claims/useClaims';
import { personDueTotal, ratesKey, type Late, type RateView } from '../rates/useRates';
import { settingsKey, type SettingsView } from '../access/useAccess';
import { DEFAULT_TERMS } from '../claims/overdue';
import type { SheetView } from '../sheet/useSheet';

/** A CSV value: wrapped in double quotes (any quote inside doubled) when it holds a comma, a quote or a line break. */
export function csvValue(v: string): string {
  return /[",\r\n]/.test(v) ? `"${v.replace(/"/g, '""')}"` : v;
}

/** The people as CSV: a header, then everyone (retired too) in list order, each line ending in a line feed. */
export function peopleCsv(
  people: PersonView[],
  claims: ClaimView[],
  rates: RateView[] | undefined,
  today: string,
  settings: SettingsView | undefined,
): string {
  const late: Late | undefined =
    settings === undefined || today === ''
      ? undefined
      : { pct: settings.latePct ?? '0.00', terms: settings.terms ?? DEFAULT_TERMS, today, policyDate: settings.policyDate || today };
  const lines = [['name', 'grade', 'retired-from', 'due-total']];
  for (const p of people) {
    const mine = claims.filter((c) => c.personId === p.id);
    lines.push([p.name, p.grade, p.retiredFrom ?? '', personDueTotal(p, mine, rates, today, settings?.floor, late)]);
  }
  return lines.map((l) => l.map(csvValue).join(',') + '\n').join('');
}

// A button that downloads the people as a CSV file. The sheet is re-read from the store first, so
// the file holds what the screen shows once it is up to date.
function ExportPeople({ sheetId }: { sheetId: string; user: string }) {
  const queryClient = useQueryClient();
  const [busy, setBusy] = useState(false);

  const exportCsv = async () => {
    setBusy(true);
    try {
      await queryClient.refetchQueries({ queryKey: ['sheet', sheetId], type: 'active' });
      const csv = peopleCsv(
        queryClient.getQueryData<PersonView[]>(peopleKey(sheetId)) ?? [],
        queryClient.getQueryData<ClaimView[]>(claimsKey(sheetId)) ?? [],
        queryClient.getQueryData<RateView[]>(ratesKey(sheetId)),
        queryClient.getQueryData<SheetView>(['sheet', sheetId])?.today ?? '',
        queryClient.getQueryData<SettingsView>(settingsKey(sheetId)),
      );
      const url = URL.createObjectURL(new Blob([csv], { type: 'text/csv;charset=utf-8' }));
      const a = document.createElement('a');
      a.href = url;
      a.download = `people-${sheetId}.csv`;
      document.body.appendChild(a);
      a.click();
      a.remove();
      setTimeout(() => URL.revokeObjectURL(url), 10_000);
    } finally {
      setBusy(false);
    }
  };

  return (
    <section data-testid="export-panel">
      <button type="button" data-testid="export-people" disabled={busy} onClick={() => void exportCsv()}>
        Export people (CSV)
      </button>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 11, Component: ExportPeople });
