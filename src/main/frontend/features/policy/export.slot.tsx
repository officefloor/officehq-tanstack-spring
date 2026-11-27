import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { SheetBody } from '../../slots/defs/sheetBody';
import { csvValue } from '../people/export.slot';
import { gradeOn, holdsOf, peopleKey, type PersonView } from '../people/usePeople';
import { claimsKey, counts, type ClaimView } from '../claims/useClaims';
import { claimDue, lateOf, ratesKey, sumSkippingNa, type RateView } from '../rates/useRates';
import { settingsKey, type SettingsView } from '../access/useAccess';
import type { SheetView } from '../sheet/useSheet';
import { fetchPolicyVersions, type PolicyVersionView } from './usePolicyVersions';

/** A claim's policy version: the number of the sheet's versions in force on its date (0: none). */
function versionOf(c: ClaimView, versions: PolicyVersionView[]): number {
  return versions.filter((v) => v.from === null || v.from <= c.date).length;
}

/**
 * The policy versions as CSV: a header, then one line per version, oldest first — its number, from-date
 * (blank: in force always), key, value, how many claims have it as their policy version, and the due (as
 * shown now) of those of them that count, added up (skipping n/a). Quoted and ended like the people export.
 */
export function policyCsv(
  versions: PolicyVersionView[],
  people: PersonView[],
  claims: ClaimView[],
  rates: RateView[] | undefined,
  today: string,
  settings: SettingsView | undefined,
): string {
  const late = lateOf(settings, today);
  const byId = new Map(people.map((p) => [p.id, p]));
  const holds = holdsOf(people);
  const lines = [['version', 'from', 'key', 'value', 'claims', 'due-total']];
  for (const v of versions) {
    const dues = claims
      .filter((c) => versionOf(c, versions) === v.number && byId.has(c.personId) && counts(c, holds))
      .map((c) => claimDue(c, rates, gradeOn(byId.get(c.personId)!, c.date), settings?.floor, late));
    lines.push([String(v.number), v.from ?? '', v.key, v.value ?? '', String(v.claims), sumSkippingNa(dues)]);
  }
  return lines.map((l) => l.map(csvValue).join(',') + '\n').join('');
}

// A button that downloads the policy versions as a CSV file. The sheet and its policy versions are re-read
// from the store first, so the file holds what the store holds now.
function ExportPolicy({ sheetId }: { sheetId: string; user: string }) {
  const queryClient = useQueryClient();
  const [busy, setBusy] = useState(false);

  const exportCsv = async () => {
    setBusy(true);
    try {
      const [versions] = await Promise.all([
        fetchPolicyVersions(sheetId),
        queryClient.refetchQueries({ queryKey: ['sheet', sheetId], type: 'active' }),
      ]);
      const csv = policyCsv(
        versions,
        queryClient.getQueryData<PersonView[]>(peopleKey(sheetId)) ?? [],
        queryClient.getQueryData<ClaimView[]>(claimsKey(sheetId)) ?? [],
        queryClient.getQueryData<RateView[]>(ratesKey(sheetId)),
        queryClient.getQueryData<SheetView>(['sheet', sheetId])?.today ?? '',
        queryClient.getQueryData<SettingsView>(settingsKey(sheetId)),
      );
      const url = URL.createObjectURL(new Blob([csv], { type: 'text/csv;charset=utf-8' }));
      const a = document.createElement('a');
      a.href = url;
      a.download = `policy-${sheetId}.csv`;
      document.body.appendChild(a);
      a.click();
      a.remove();
      setTimeout(() => URL.revokeObjectURL(url), 10_000);
    } finally {
      setBusy(false);
    }
  };

  return (
    <section data-testid="export-policy-panel">
      <button type="button" data-testid="export-policy" disabled={busy} onClick={() => void exportCsv()}>
        Export policy versions (CSV)
      </button>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 7.67, Component: ExportPolicy });
