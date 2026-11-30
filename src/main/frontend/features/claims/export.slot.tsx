import { SheetBody } from '../../slots/defs/sheetBody';
import { useSettings } from '../access/access';
import { csvField } from '../people/export.slot';
import { type Person, usePeople } from '../people/people';
import { periodOf, usePeriods } from '../periods/periods';
import { useRates } from '../rates/rates';
import { useSheetToday } from '../session/session';
import { type Claim, figure, type Late, useClaims } from './claims';

/** The claims as CSV: a header line, then one line per claim, people in list order (retired people
 *  included) and each person's claims oldest first (the reverse of their newest-first list), with
 *  the number, date, amount, due, status and period as the claim's row shows them. Quoting and line
 *  ends as the people export. */
export function claimsCsv(people: Person[], claims: Claim[], dueOf: (c: Claim, p: Person) => string,
  periodName: (c: Claim) => string): string {
  const lines = [['person', 'number', 'date', 'amount', 'due', 'status', 'period']];
  for (const p of people) {
    const mine = claims.filter((c) => c.personId === p.id).reverse();
    for (const c of mine) {
      lines.push([p.name, c.number ?? '', c.date, c.amount, dueOf(c, p), c.status, periodName(c)]);
    }
  }
  return lines.map((l) => l.map(csvField).join(',') + '\n').join('');
}

/** The button that downloads the sheet's claims as a CSV file. */
function ExportClaims({ sheet }: { sheet: string }) {
  const people = usePeople(sheet);
  const claims = useClaims(sheet);
  const rates = useRates(sheet);
  const periods = usePeriods(sheet);
  const settings = useSettings(sheet).data;
  const today = useSheetToday();
  const loaded = people.data && claims.data && rates.data && periods.data && settings && today;
  const download = () => {
    if (!loaded) return;
    const late: Late = { terms: settings.terms, today, pct: settings.latePct, policy: settings.policyDate };
    const csv = claimsCsv(
      people.data!,
      claims.data!,
      (c, p) => figure(c, rates.data, p.grades, settings.floor, late),
      (c) => periodOf(periods.data, c.dueBy ?? c.date)?.name ?? '',
    );
    const url = URL.createObjectURL(new Blob([csv], { type: 'text/csv;charset=utf-8' }));
    const a = document.createElement('a');
    a.href = url;
    a.download = `claims-${sheet}.csv`;
    document.body.appendChild(a);
    a.click();
    a.remove();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  };
  return (
    <section>
      <button type="button" data-testid="export-claims" disabled={!loaded} onClick={download}>
        Export claims (CSV)
      </button>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 11.5, Component: ExportClaims });
