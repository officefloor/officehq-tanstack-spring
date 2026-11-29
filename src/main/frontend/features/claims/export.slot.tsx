import { HomePage } from '../../slots/defs/homePage';
import { csvValue } from '../people/export.slot';
import { gradesOf, usePeople } from '../people/people';
import { periodOf, usePeriods } from '../periods/periods';
import { NA, claimDue, format, useRates } from '../rates/rates';
import { useFloor, useLate } from '../settings/settings';
import { useClaims } from './claims';

// Downloads the claims as a CSV file: people in list order (retired people included, shown or not), each person's
// claims oldest first, with the figures as the claims list shows them (an empty number or period, n/a for a due no
// rate applies to). Quoting and line ends as the people export.
function ExportClaims({ sheet }: { sheet: string }) {
  const people = usePeople(sheet);
  const claims = useClaims(sheet);
  const rates = useRates(sheet).data;
  const periods = usePeriods(sheet).data;
  const floor = useFloor(sheet);
  const late = useLate(sheet);

  const download = () => {
    const lines = ['person,number,date,amount,due,status,period'];
    const all = claims.data ?? [];
    for (const p of people.data ?? []) {
      const grade = gradesOf(p);
      // The list is newest first; the export runs oldest first.
      const mine = all.filter((c) => c.personId === p.id).reverse();
      for (const c of mine) {
        const due = claimDue(c, grade, rates, floor, late);
        lines.push(
          [
            p.name,
            c.number == null ? '' : String(c.number),
            c.date,
            c.amount,
            due === undefined ? NA : format(due),
            c.status,
            periodOf(periods, c.dueBy)?.name ?? '',
          ].map(csvValue).join(','),
        );
      }
    }
    const blob = new Blob([lines.map((l) => l + '\n').join('')], { type: 'text/csv;charset=utf-8' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = `claims-${sheet}.csv`;
    document.body.appendChild(a);
    a.click();
    a.remove();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  };

  return (
    <p>
      <button type="button" data-testid="export-claims" onClick={download}>
        Export claims (CSV)
      </button>
    </p>
  );
}

export const contribution = HomePage.fill({ order: 22, Component: ExportClaims });
