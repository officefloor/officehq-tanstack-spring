import { useMutation } from '@tanstack/react-query';
import { HomeMain } from '../../slots/defs/homeMain';
import { getJson } from '../../api/http';
import { useCurrentSheet, useCurrentUser } from '../session/session';
import { gradeOn } from '../people/people';
import type { Person } from '../people/people';
import type { Claim } from '../claims/claims';
import { ratesOn } from '../rates/rates';
import type { Rate } from '../rates/rates';
import { personDueTotal } from '../rates/rates.slot';
import type { SheetInfo } from '../sheet/sheet';

// Downloads the sheet's people as a CSV file: name, grade in force today, retired-from (or nothing)
// and due-total as shown — one line per person in list order, retired people included. The sheet
// is re-read from the store when the button is pressed, so the file holds what it holds now.

/** A CSV value: wrapped in double quotes (any quote inside doubled) when it holds a comma, a quote or a line break. */
export function csvValue(v: string): string {
  return /[",\r\n]/.test(v) ? `"${v.replace(/"/g, '""')}"` : v;
}

/** The people as CSV: a header line, then one line per person; every line ends with a line feed. */
export function peopleCsv(info: SheetInfo, people: Person[], claims: Claim[], rates: Rate[]): string {
  const late = { pct: info.latePct, terms: info.terms, today: info.today, policy: info.policyDate ?? info.today, cap: info.cap };
  const byGrade = ratesOn(rates, info.today);
  const lines = [['name', 'grade', 'retired-from', 'due-total']];
  for (const p of people) {
    lines.push([
      p.name,
      gradeOn(p, info.today) ?? '',
      p.retiredFrom ?? '',
      personDueTotal(p, claims, rates, byGrade, info.floor, late),
    ]);
  }
  return lines.map((l) => l.map(csvValue).join(',') + '\n').join('');
}

function saveFile(name: string, text: string) {
  const url = URL.createObjectURL(new Blob([text], { type: 'text/csv;charset=utf-8' }));
  const a = document.createElement('a');
  a.href = url;
  a.download = name;
  document.body.appendChild(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 10_000);
}

function ExportPeople() {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const exportPeople = useMutation({
    mutationFn: async () => {
      const base = `/api/sheets/${encodeURIComponent(sheet)}`;
      const [info, people, claims, rates] = await Promise.all([
        getJson<SheetInfo>(base),
        getJson<Person[]>(`${base}/people`),
        getJson<Claim[]>(`${base}/claims`),
        getJson<Rate[]>(`${base}/rates`),
      ]);
      saveFile(`people-${sheet}.csv`, peopleCsv(info, people, claims, rates));
    },
  });
  if (!user || !sheet) return null;

  return (
    <section data-testid="export">
      <button
        type="button"
        data-testid="export-people"
        disabled={exportPeople.isPending}
        onClick={() => exportPeople.mutate()}
      >
        Export people (CSV)
      </button>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 11, Component: ExportPeople });
