import { SheetBody } from '../../slots/defs/sheetBody';
import { useSettings } from '../access/access';
import { useClaims } from '../claims/claims';
import { csvField } from '../people/export.slot';
import { usePeople } from '../people/people';
import { useRates } from '../rates/rates';
import { useSheetToday } from '../session/session';
import { carriedDue, closedPersonCarried, closedPersonDue, fixed, periodDue, useOpenings, usePeriods } from './periods';

/** The period figures as CSV: a header line, then one line per person and period, people in list
 *  order and periods in the order added, with each figure and carried figure as the person's row
 *  shows it. Every line ends with a line feed. */
export function periodsCsv(rows: string[][]): string {
  return [['person', 'period', 'figure', 'carried'], ...rows].map((l) => l.map(csvField).join(',') + '\n').join('');
}

/** The button that downloads each person's period figures as a CSV file. */
function ExportPeriods({ sheet }: { sheet: string }) {
  const periods = usePeriods(sheet);
  const claims = useClaims(sheet);
  const people = usePeople(sheet);
  const rates = useRates(sheet);
  const settings = useSettings(sheet).data;
  const openings = useOpenings(sheet);
  const today = useSheetToday();
  const loaded = periods.data && claims.data && people.data && rates.data && settings && openings.data && today;
  const download = () => {
    if (!loaded) return;
    const late = { terms: settings.terms, today, pct: settings.latePct, policy: settings.policyDate };
    const added = [...periods.data!].sort((a, b) => a.id - b.id);
    const rows: string[][] = [];
    for (const person of people.data!) {
      for (const p of added) {
        const figure = fixed(p)
          ? closedPersonDue(p, person.id)
          : periodDue(p, claims.data!, people.data!, rates.data, settings.floor, late, person.id);
        const carried = fixed(p)
          ? closedPersonCarried(p, person.id)
          : carriedDue(p, periods.data!, claims.data!, people.data!, rates.data, settings.floor, late, person.id,
            openings.data);
        rows.push([person.name, p.name, figure, carried]);
      }
    }
    const url = URL.createObjectURL(new Blob([periodsCsv(rows)], { type: 'text/csv;charset=utf-8' }));
    const a = document.createElement('a');
    a.href = url;
    a.download = `periods-${sheet}.csv`;
    document.body.appendChild(a);
    a.click();
    a.remove();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  };
  return (
    <section>
      <button type="button" data-testid="export-periods" disabled={!loaded} onClick={download}>
        Export period figures (CSV)
      </button>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 6.1, Component: ExportPeriods });
