import { HomePage } from '../../slots/defs/homePage';
import { useClaims } from '../claims/claims';
import { NA, format, useRates } from '../rates/rates';
import { personDue, useDueCap } from '../rates/due.slot';
import { useFloor, useLate } from '../settings/settings';
import { useSheetToday } from '../sheet/today';
import { gradeOn, usePeople } from './people';

/** One CSV value: wrapped in double quotes (any quote inside doubled) when it holds a comma, a quote or a line break. */
export function csvValue(v: string): string {
  return /[",\r\n]/.test(v) ? `"${v.replace(/"/g, '""')}"` : v;
}

// Downloads the people as a CSV file: every person in list order (retired people included) with the grade in force on
// the sheet's today, the retired-from date (blank when not retired) and the due-total as the list shows it.
function ExportPeople({ sheet }: { sheet: string }) {
  const people = usePeople(sheet);
  const claims = useClaims(sheet);
  const rates = useRates(sheet).data;
  const today = useSheetToday(sheet);
  const floor = useFloor(sheet);
  const late = useLate(sheet);
  const cap = useDueCap(sheet);

  const download = () => {
    const lines = ['name,grade,retired-from,due-total'];
    for (const p of people.data ?? []) {
      const due = personDue(p, claims.data ?? [], rates, today, floor, late, cap, people.data);
      const grade = today === undefined ? p.grade : gradeOn(p, today);
      lines.push([p.name, grade, p.retiredFrom ?? '', due === undefined ? NA : format(due)].map(csvValue).join(','));
    }
    const blob = new Blob([lines.map((l) => l + '\n').join('')], { type: 'text/csv;charset=utf-8' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = `people-${sheet}.csv`;
    document.body.appendChild(a);
    a.click();
    a.remove();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  };

  return (
    <p>
      <button type="button" data-testid="export-people" onClick={download}>
        Export people (CSV)
      </button>
    </p>
  );
}

export const contribution = HomePage.fill({ order: 21, Component: ExportPeople });
