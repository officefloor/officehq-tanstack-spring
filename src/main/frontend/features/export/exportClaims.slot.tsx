import { HomeMain } from '../../slots/defs/homeMain';
import { useClaims } from '../claims/claimsQuery';
import type { Claim } from '../claims/claimsQuery';
import type { Late } from '../claims/overdue';
import { gradeOn, usePeople } from '../people/peopleQuery';
import type { Person } from '../people/peopleQuery';
import { periodOf, usePeriods } from '../periods/periodsQuery';
import type { Period } from '../periods/periodsQuery';
import { claimDue, rateFor, useRates } from '../rates/ratesQuery';
import type { Rate } from '../rates/ratesQuery';
import { useCurrentUser, useSheetId } from '../session/session';
import { useFloor, useLate } from '../settings/settingsQuery';
import { useSheet } from '../sheet/sheetQuery';
import { csvField, download } from './csv';

/** The claims as CSV: a header line, then one line per claim — people in list order (retired
 *  people included), each person's claims oldest first — with the number, date, amount, due,
 *  status and period as the claims list shows them (an empty number or period, n/a as it is).
 *  Every line ends with a line feed. */
export function claimsCsv(people: Person[], claims: Claim[], rates: Rate[], periods: Period[], floor: string, late: Late): string {
  const lines = [['person', 'number', 'date', 'amount', 'due', 'status', 'period']];
  for (const p of people) {
    // The store lists claims newest first; the export lists them oldest first.
    const mine = claims.filter((c) => c.personId === p.id).reverse();
    for (const c of mine) {
      lines.push([
        p.name,
        c.number == null ? '' : String(c.number),
        c.date,
        c.amount,
        claimDue(c, rateFor(rates, gradeOn(p, c.date), c.date), floor, late),
        c.status,
        periodOf(periods, c.dueBy)?.name ?? '',
      ]);
    }
  }
  return lines.map((l) => l.map(csvField).join(',') + '\n').join('');
}

// The button that downloads the sheet's claims as a CSV file.
function ExportClaims() {
  const [user] = useCurrentUser();
  const [sheetId] = useSheetId();
  const sheet = useSheet(sheetId, user);
  const people = usePeople(sheetId, user, sheet.isSuccess);
  const claims = useClaims(sheetId, user, sheet.isSuccess);
  const rates = useRates(sheetId, user, sheet.isSuccess);
  const periods = usePeriods(sheetId, user, sheet.isSuccess);
  const floor = useFloor(sheetId, user, sheet.isSuccess);
  const late = useLate(sheetId, user, sheet.isSuccess);

  if (!user || !sheet.data) return null;
  const ready = Boolean(people.data && claims.data && rates.data && periods.data && floor && late);

  return (
    <section>
      <button
        type="button"
        data-testid="export-claims"
        disabled={!ready}
        onClick={() => {
          if (!ready) return;
          download(`claims-${sheetId}.csv`, claimsCsv(people.data!, claims.data!, rates.data!, periods.data!, floor!, late!));
        }}
      >
        Export claims (CSV)
      </button>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 12.1, Component: ExportClaims });
