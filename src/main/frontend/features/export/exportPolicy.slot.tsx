import { useState } from 'react';
import { HomeMain } from '../../slots/defs/homeMain';
import { countsLive, formatCents, holdsOf, toCents, useClaims } from '../claims/claimsQuery';
import type { Claim } from '../claims/claimsQuery';
import type { Late } from '../claims/overdue';
import { gradeOn, usePeople } from '../people/peopleQuery';
import type { Person } from '../people/peopleQuery';
import { claimDue, claimRate, NA, useRates } from '../rates/ratesQuery';
import type { Rate } from '../rates/ratesQuery';
import { useCurrentUser, useSheetId } from '../session/session';
import { policyVersionOn, useFloor, useLate, useSettings } from '../settings/settingsQuery';
import type { PolicyVersion } from '../settings/settingsQuery';
import { useSheet } from '../sheet/sheetQuery';
import { csvField, download } from './csv';

/** The policy versions as CSV: a header line, then one line per version, oldest first, with its
 *  number, from-date (blank when it counts always), setting key and value, how many of the sheet's
 *  claims have it as their policy version (the version in force on the claim's date, as the policy
 *  viewer counts them), and the due (as each claim row shows it) of those of them that count toward
 *  the live totals, added up (n/a skipped; 0.00 with none). Every line ends with a line feed. */
export function policyCsv(versions: PolicyVersion[], people: Person[], claims: Claim[], rates: Rate[], floor: string, late: Late): string {
  const held = holdsOf(people);
  const byId = new Map(people.map((p) => [p.id, p]));
  const count = new Map<number, number>();
  const cents = new Map<number, number>();
  for (const c of claims) {
    const n = policyVersionOn(versions, c.date);
    count.set(n, (count.get(n) ?? 0) + 1);
    const person = byId.get(c.personId);
    if (!person || !countsLive(c, held, late.today)) continue;
    const d = claimDue(c, claimRate(rates, gradeOn(person, c.date), c), floor, late);
    if (d !== NA) cents.set(n, (cents.get(n) ?? 0) + toCents(d));
  }
  const lines = [['version', 'from', 'key', 'value', 'claims', 'due-total']];
  for (const v of versions) {
    lines.push([String(v.number), v.from ?? '', v.key, v.value ?? '', String(count.get(v.number) ?? 0),
      formatCents(cents.get(v.number) ?? 0)]);
  }
  return lines.map((l) => l.map(csvField).join(',') + '\n').join('');
}

// The button that downloads the policy versions, with their claims' count and due-total, as a CSV file.
function ExportPolicy() {
  const [user] = useCurrentUser();
  const [sheetId] = useSheetId();
  const sheet = useSheet(sheetId, user);
  const settings = useSettings(sheetId, user, sheet.isSuccess);
  const people = usePeople(sheetId, user, sheet.isSuccess);
  const claims = useClaims(sheetId, user, sheet.isSuccess);
  const rates = useRates(sheetId, user, sheet.isSuccess);
  const floor = useFloor(sheetId, user, sheet.isSuccess);
  const late = useLate(sheetId, user, sheet.isSuccess);
  const [busy, setBusy] = useState(false);

  if (!user || !sheet.data) return null;
  const ready = Boolean(settings.data && people.data && claims.data && rates.data && floor && late);

  return (
    <section>
      <button
        type="button"
        data-testid="export-policy"
        disabled={!ready || busy}
        onClick={() => {
          if (!ready) return;
          setBusy(true);
          void Promise.all([settings.refetch(), people.refetch(), claims.refetch(), rates.refetch()])
            .then(([s, p, c, r]) => {
              download(`policy-${sheetId}.csv`, policyCsv(s.data?.policyVersions ?? [], p.data ?? people.data!,
                c.data ?? claims.data!, r.data ?? rates.data!, s.data?.floor ?? floor!, late!));
            })
            .finally(() => setBusy(false));
        }}
      >
        Export policy versions (CSV)
      </button>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 12.35, Component: ExportPolicy });
