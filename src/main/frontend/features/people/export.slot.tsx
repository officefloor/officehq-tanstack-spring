import { SheetBody } from '../../slots/defs/sheetBody';
import { useSettings } from '../access/access';
import { type Late, personDueOf, useClaims } from '../claims/claims';
import { fromHundredths, NA, useRates } from '../rates/rates';
import { useSheetToday } from '../session/session';
import { gradeOn, type Person, usePeople } from './people';
import { useCutTotals } from '../pools/pools';

/** A CSV field: wrapped in double quotes (any quote inside doubled) when it holds a comma, a quote or a line break. */
export function csvField(value: string): string {
  return /[",\r\n]/.test(value) ? `"${value.replace(/"/g, '""')}"` : value;
}

/** The people as CSV: a header line, then one line per person in list order (retired people
 *  included) with the grade in force today, the retired-from date or nothing, and the due-total as
 *  the row shows it. Every line ends with a line feed. */
export function peopleCsv(people: Person[], dueOf: (p: Person) => string, today: string): string {
  const lines = [['name', 'grade', 'retired-from', 'due-total']];
  for (const p of people) {
    lines.push([p.name, gradeOn(p.grades, today) ?? p.grade, p.retiredFrom ?? '', dueOf(p)]);
  }
  return lines.map((l) => l.map(csvField).join(',') + '\n').join('');
}

/** The button that downloads the sheet's people as a CSV file. */
function ExportPeople({ sheet }: { sheet: string }) {
  const people = usePeople(sheet);
  const claims = useClaims(sheet);
  const rates = useRates(sheet);
  const settings = useSettings(sheet).data;
  const cuts = useCutTotals(sheet);
  const today = useSheetToday();
  const loaded = people.data && claims.data && rates.data && settings && today;
  const download = () => {
    if (!loaded) return;
    const late: Late = { terms: settings.terms, today, pct: settings.latePct, policy: settings.policyDate, cap: settings.cap, caps: settings.caps, cuts };
    const due = (p: Person) => {
      const d = personDueOf(p, claims.data!, people.data!, rates.data, settings.floor, late);
      return d === undefined ? NA : fromHundredths(d);
    };
    const csv = peopleCsv(people.data!, due, today);
    const url = URL.createObjectURL(new Blob([csv], { type: 'text/csv;charset=utf-8' }));
    const a = document.createElement('a');
    a.href = url;
    a.download = `people-${sheet}.csv`;
    document.body.appendChild(a);
    a.click();
    a.remove();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  };
  return (
    <section>
      <button type="button" data-testid="export-people" disabled={!loaded} onClick={download}>
        Export people (CSV)
      </button>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 11, Component: ExportPeople });
