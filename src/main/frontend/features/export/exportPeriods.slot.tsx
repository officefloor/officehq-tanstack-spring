import { HomeMain } from '../../slots/defs/homeMain';
import { useClaims } from '../claims/claimsQuery';
import type { Claim } from '../claims/claimsQuery';
import type { Late } from '../claims/overdue';
import { usePeople } from '../people/peopleQuery';
import type { Person } from '../people/peopleQuery';
import { closedPersonCarried, closedPersonDueTotal, personPeriodCarried, personPeriodDueTotal } from '../periods/periodDueTotal';
import { usePeriods } from '../periods/periodsQuery';
import type { Period } from '../periods/periodsQuery';
import { useRates } from '../rates/ratesQuery';
import type { Rate } from '../rates/ratesQuery';
import { useCurrentUser, useSheetId } from '../session/session';
import { useFloor, useLate } from '../settings/settingsQuery';
import { useSheet } from '../sheet/sheetQuery';
import { csvField, download } from './csv';

/** The period figures as CSV: a header line, then one line per person and period — people in list
 *  order (retired people included), periods in the order added — with the person's due-total and
 *  carried figure for the period as the people rows show them (fixed while the period is closed).
 *  Every line ends with a line feed. */
export function periodsCsv(people: Person[], periods: Period[], claims: Claim[], rates: Rate[], floor: string, late: Late): string {
  const lines = [['person', 'period', 'figure', 'carried']];
  for (const person of people) {
    for (const p of periods) {
      lines.push([
        person.name,
        p.name,
        p.closed ? closedPersonDueTotal(p, person) : personPeriodDueTotal(p, person, claims, rates, floor, late),
        p.closed ? closedPersonCarried(p, person) : personPeriodCarried(p, periods, person, claims, rates, floor, late),
      ]);
    }
  }
  return lines.map((l) => l.map(csvField).join(',') + '\n').join('');
}

// The button that downloads each person's period figures as a CSV file.
function ExportPeriods() {
  const [user] = useCurrentUser();
  const [sheetId] = useSheetId();
  const sheet = useSheet(sheetId, user);
  const people = usePeople(sheetId, user, sheet.isSuccess);
  const periods = usePeriods(sheetId, user, sheet.isSuccess);
  const claims = useClaims(sheetId, user, sheet.isSuccess);
  const rates = useRates(sheetId, user, sheet.isSuccess);
  const floor = useFloor(sheetId, user, sheet.isSuccess);
  const late = useLate(sheetId, user, sheet.isSuccess);

  if (!user || !sheet.data) return null;
  const ready = Boolean(people.data && periods.data && claims.data && rates.data && floor && late);

  return (
    <section>
      <button
        type="button"
        data-testid="export-periods"
        disabled={!ready}
        onClick={() => {
          if (!ready) return;
          download(`periods-${sheetId}.csv`, periodsCsv(people.data!, periods.data!, claims.data!, rates.data!, floor!, late!));
        }}
      >
        Export period figures (CSV)
      </button>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 12.3, Component: ExportPeriods });
