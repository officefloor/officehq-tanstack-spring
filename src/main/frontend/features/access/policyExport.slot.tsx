import { SheetBody } from '../../slots/defs/sheetBody';
import { type PolicyLine, policyVersionOn, usePolicyLines, useSettings } from './access';
import { type Claim, claimDue, counts, type Late, live, useClaims } from '../claims/claims';
import { csvField } from '../people/export.slot';
import { type Person, usePeople } from '../people/people';
import { fromHundredths, type Rate, useRates } from '../rates/rates';
import { useSheetToday } from '../session/session';

/** The policy versions as CSV: a header line, then one line per version, oldest first, with its number,
 *  its from-date (blank when it has none), the setting it changed, its value, the count of the sheet's
 *  claims whose policy version it is, and the due (as each claim's row shows it) of those of them that
 *  count in a live total, added up (an n/a figure adds nothing). Every line ends with a line feed. */
export function policyCsv(lines: PolicyLine[], claims: Claim[], people: Person[], rates: Rate[] | undefined,
  floor: string, late: Late): string {
  const versions = lines.map((l) => ({ number: l.number, key: l.key, from: l.from }));
  const byId = new Map(people.map((p) => [p.id, p]));
  const sums = new Map<number, bigint>();
  for (const c of live(claims, people, late.today).filter(counts)) {
    const n = policyVersionOn(versions, c.date);
    const d = claimDue(c, rates, byId.get(c.personId)?.grades, floor, late);
    if (d !== undefined) sums.set(n, (sums.get(n) ?? 0n) + d);
  }
  const rows = [['version', 'from', 'key', 'value', 'claims', 'due-total']];
  for (const l of lines) {
    rows.push([String(l.number), l.from ?? '', l.key, l.value ?? '', String(l.claims),
      fromHundredths(sums.get(l.number) ?? 0n)]);
  }
  return rows.map((r) => r.map(csvField).join(',') + '\n').join('');
}

/** The button that downloads the sheet's policy versions as a CSV file (re-read when pressed). */
function ExportPolicy({ sheet }: { sheet: string }) {
  const lines = usePolicyLines(sheet);
  const claims = useClaims(sheet);
  const people = usePeople(sheet);
  const rates = useRates(sheet);
  const settings = useSettings(sheet).data;
  const today = useSheetToday();
  const loaded = lines.data && claims.data && people.data && rates.data && settings && today;
  const download = async () => {
    if (!loaded) return;
    const [l, c] = await Promise.all([lines.refetch(), claims.refetch()]);
    const late: Late = { terms: settings.terms, today, pct: settings.latePct, policy: settings.policyDate };
    const csv = policyCsv(l.data ?? lines.data!, c.data ?? claims.data!, people.data!, rates.data, settings.floor, late);
    const url = URL.createObjectURL(new Blob([csv], { type: 'text/csv;charset=utf-8' }));
    const a = document.createElement('a');
    a.href = url;
    a.download = `policy-${sheet}.csv`;
    document.body.appendChild(a);
    a.click();
    a.remove();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  };
  return (
    <section>
      <button type="button" data-testid="export-policy" disabled={!loaded} onClick={() => void download()}>
        Export policy versions (CSV)
      </button>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 4.61, Component: ExportPolicy });
