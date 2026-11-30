import { PersonRow } from '../../slots/defs/personRow';
import { useSettings } from '../access/access';
import { bound, type Claim, figure, type Late, useClaims } from '../claims/claims';
import { csvField } from '../people/export.slot';
import { usePeople } from '../people/people';
import { useRates } from '../rates/rates';
import { useSheetToday } from '../session/session';

/** A person's statement as CSV: a header line, then one line per claim of theirs bound by their last
 *  statement, oldest first (the reverse of their newest-first list), with the number, date, amount,
 *  the bound figure as the claim's row shows it, and the status. Quoting and line ends as the people export. */
export function statementCsv(claims: Claim[], figureOf: (c: Claim) => string): string {
  const lines = [['number', 'date', 'amount', 'figure', 'status']];
  for (const c of [...claims].reverse()) {
    lines.push([c.number ?? '', c.date, c.amount, figureOf(c), c.status]);
  }
  return lines.map((l) => l.map(csvField).join(',') + '\n').join('');
}

/** The button that downloads the person's statement as a CSV file. */
function PersonExportStatement({ sheet, personId }: { sheet: string; personId: number }) {
  const people = usePeople(sheet);
  const claims = useClaims(sheet);
  const rates = useRates(sheet);
  const settings = useSettings(sheet).data;
  const today = useSheetToday();
  const loaded = people.data && claims.data && rates.data && settings && today;
  const download = () => {
    if (!loaded) return;
    const person = people.data!.find((p) => p.id === personId);
    const late: Late = { terms: settings.terms, today, pct: settings.latePct, policy: settings.policyDate };
    const mine = claims.data!.filter((c) => c.personId === personId && bound(c));
    const csv = statementCsv(mine, (c) => figure(c, rates.data, person?.grades, settings.floor, late));
    const url = URL.createObjectURL(new Blob([csv], { type: 'text/csv;charset=utf-8' }));
    const a = document.createElement('a');
    a.href = url;
    a.download = `statement-${sheet}-${personId}.csv`;
    document.body.appendChild(a);
    a.click();
    a.remove();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  };
  return (
    <td>
      <button type="button" data-testid="person-export-statement" disabled={!loaded} onClick={download}>
        Export statement (CSV)
      </button>
    </td>
  );
}

export const contribution = PersonRow.fill({ order: 21, Component: PersonExportStatement });
