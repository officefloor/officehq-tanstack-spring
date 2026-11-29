import { HomePage } from '../../slots/defs/homePage';
import { useClaims } from '../claims/claims';
import { csvValue } from '../people/export.slot';
import { usePeople } from '../people/people';
import { format, useRates } from '../rates/rates';
import { useFloor, useLate } from '../settings/settings';
import { personPeriodCarried, personPeriodDue, usePeriods } from './periods';

// Downloads the period figures as a CSV file: a header line, then one line per person and period — people in list
// order, periods in the order added — with each person's due-total and carried figure for the period as the person
// rows show them (unlocalised, as every export is).
function ExportPeriods({ sheet }: { sheet: string }) {
  const people = usePeople(sheet);
  const periods = usePeriods(sheet);
  const claims = useClaims(sheet);
  const rates = useRates(sheet).data;
  const floor = useFloor(sheet);
  const late = useLate(sheet);

  const download = () => {
    const all = periods.data ?? [];
    const added = [...all].sort((a, b) => a.id - b.id);
    const lines = ['person,period,figure,carried'];
    for (const person of people.data ?? []) {
      for (const p of added) {
        const due = personPeriodDue(p, person, claims.data ?? [], rates, floor, late);
        const carried = personPeriodCarried(p, all, person, claims.data ?? [], rates, floor, late);
        lines.push([person.name, p.name, format(due), format(carried)].map(csvValue).join(','));
      }
    }
    const blob = new Blob([lines.map((l) => l + '\n').join('')], { type: 'text/csv;charset=utf-8' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = `periods-${sheet}.csv`;
    document.body.appendChild(a);
    a.click();
    a.remove();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  };

  return (
    <p>
      <button type="button" data-testid="export-periods" onClick={download}>
        Export periods (CSV)
      </button>
    </p>
  );
}

export const contribution = HomePage.fill({ order: 21.65, Component: ExportPeriods });
