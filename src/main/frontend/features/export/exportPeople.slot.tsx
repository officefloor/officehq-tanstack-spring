import { HomeMain } from '../../slots/defs/homeMain';
import { useClaims } from '../claims/claimsQuery';
import type { Claim } from '../claims/claimsQuery';
import type { Late } from '../claims/overdue';
import { gradeOn, usePeople } from '../people/peopleQuery';
import type { Person } from '../people/peopleQuery';
import { dueTotal } from '../rates/dueTotal';
import { useRates } from '../rates/ratesQuery';
import type { Rate } from '../rates/ratesQuery';
import { useCurrentUser, useSheetId } from '../session/session';
import { csvField, download } from './csv';
import { useFloor, useLate } from '../settings/settingsQuery';
import { useSheet } from '../sheet/sheetQuery';

/** The people as CSV: a header line, then one line per person in list order (retired people
 *  included) with the grade in force today, the retired-from date or nothing, and the due-total
 *  as the list shows it. Every line ends with a line feed. */
export function peopleCsv(people: Person[], claims: Claim[], rates: Rate[], today: string, floor: string, late: Late): string {
  const lines = [['name', 'grade', 'retired-from', 'due-total']];
  for (const p of people) {
    lines.push([p.name, gradeOn(p, today), p.retiredFrom ?? '', dueTotal(p, claims, rates, today, floor, late, people)]);
  }
  return lines.map((l) => l.map(csvField).join(',') + '\n').join('');
}

// The button that downloads the sheet's people as a CSV file.
function ExportPeople() {
  const [user] = useCurrentUser();
  const [sheetId] = useSheetId();
  const sheet = useSheet(sheetId, user);
  const people = usePeople(sheetId, user, sheet.isSuccess);
  const claims = useClaims(sheetId, user, sheet.isSuccess);
  const rates = useRates(sheetId, user, sheet.isSuccess);
  const floor = useFloor(sheetId, user, sheet.isSuccess);
  const late = useLate(sheetId, user, sheet.isSuccess);

  if (!user || !sheet.data) return null;
  const today = sheet.data.today ?? '';
  const ready = Boolean(people.data && claims.data && rates.data && today && floor && late);

  return (
    <section data-testid="export">
      <button
        type="button"
        data-testid="export-people"
        disabled={!ready}
        onClick={() => {
          if (!ready) return;
          download(`people-${sheetId}.csv`, peopleCsv(people.data!, claims.data!, rates.data!, today, floor!, late!));
        }}
      >
        Export people (CSV)
      </button>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 12, Component: ExportPeople });
