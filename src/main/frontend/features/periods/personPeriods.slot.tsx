import { Fragment } from 'react';
import { PersonColumnCells, PersonColumnHeads } from '../../slots/defs/personColumns';
import { useClaims } from '../claims/claimsQuery';
import type { Person } from '../people/peopleQuery';
import { useRates } from '../rates/ratesQuery';
import { useCurrentUser, useSheetId } from '../session/session';
import { useFloor, useLate } from '../settings/settingsQuery';
import { closedPersonCarried, closedPersonDueTotal, personPeriodCarried, personPeriodDueTotal } from './periodDueTotal';
import { usePeriods } from './periodsQuery';

// Two columns of the people table per period on the sheet: the person's due-total for that period,
// and their carried figure (still-open due from earlier periods); both fixed while it is closed.
function PeriodHeads() {
  const [user] = useCurrentUser();
  const [sheetId] = useSheetId();
  const periods = usePeriods(sheetId, user);
  return (
    <>
      {(periods.data ?? []).map((p) => (
        <Fragment key={p.id}>
          <th>Due {p.name}</th>
          <th>Carried {p.name}</th>
        </Fragment>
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
        <Fragment key={p.id}>
          <td data-testid={`person-period-${p.name}-due-total`}>
            {p.closed
              ? closedPersonDueTotal(p, person)
              : claims.data && rates.data && floor && late
                ? personPeriodDueTotal(p, person, claims.data, rates.data, floor, late)
                : ''}
          </td>
          <td data-testid={`person-period-${p.name}-carried`}>
            {p.closed
              ? closedPersonCarried(p, person)
              : periods.data && claims.data && rates.data && floor && late
              ? personPeriodCarried(p, periods.data, person, claims.data, rates.data, floor, late)
              : ''}
          </td>
        </Fragment>
      ))}
    </>
  );
}

export const contributions = [
  PersonColumnHeads.fill({ order: 15.7, Component: PeriodHeads }),
  PersonColumnCells.fill({ order: 15.7, Component: PeriodCells }),
];
