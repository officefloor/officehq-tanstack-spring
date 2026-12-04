import { PersonColumnCells, PersonColumnHeads } from '../../slots/defs/personColumns';
import { useClaims } from '../claims/claimsQuery';
import type { Person } from '../people/peopleQuery';
import { useRates } from '../rates/ratesQuery';
import { useCurrentUser, useSheetId } from '../session/session';
import { useFloor, useLate } from '../settings/settingsQuery';
import { closedPersonDueTotal, personPeriodDueTotal } from './periodDueTotal';
import { usePeriods } from './periodsQuery';

// A column of the people table per period on the sheet: the person's due-total for that period.
function PeriodHeads() {
  const [user] = useCurrentUser();
  const [sheetId] = useSheetId();
  const periods = usePeriods(sheetId, user);
  return (
    <>
      {(periods.data ?? []).map((p) => (
        <th key={p.id}>Due {p.name}</th>
      ))}
    </>
  );
}

function PeriodCells({ person, sheetId, user }: { person: Person; sheetId: string; user: string }) {
  const periods = usePeriods(sheetId, user);
  const claims = useClaims(sheetId, user);
  const rates = useRates(sheetId, user);
  const floor = useFloor(sheetId, user);
  const late = useLate(sheetId, user);
  return (
    <>
      {(periods.data ?? []).map((p) => (
        <td key={p.id} data-testid={`person-period-${p.name}-due-total`}>
          {p.closed
            ? closedPersonDueTotal(p, person)
            : claims.data && rates.data && floor && late
              ? personPeriodDueTotal(p, person, claims.data, rates.data, floor, late)
              : ''}
        </td>
      ))}
    </>
  );
}

export const contributions = [
  PersonColumnHeads.fill({ order: 15.7, Component: PeriodHeads }),
  PersonColumnCells.fill({ order: 15.7, Component: PeriodCells }),
];
