import { Fragment } from 'react';
import { PersonCells, PersonHead } from '../../slots/defs/personRow';
import { usePeople, type PersonView } from '../people/usePeople';
import { useClaims } from '../claims/useClaims';
import { useLate, useRates } from '../rates/useRates';
import { useSettings } from '../access/useAccess';
import { personPeriodCarried, personPeriodDueTotal, usePeriods } from './usePeriods';

// Each person's due-total and carried figure for every period on the sheet, two columns per period.
// The due-total is live while the period is open, the figure fixed when it was closed otherwise
// (0.00 for a person added since); the carried figure is always live (see personPeriodCarried).
function PeriodsHead({ sheetId }: { sheetId: string; user: string }) {
  const periods = usePeriods(sheetId);
  return (
    <>
      {(periods.data ?? []).map((p) => (
        <Fragment key={p.id}>
          <th>{p.name} due</th>
          <th>{p.name} carried</th>
        </Fragment>
      ))}
    </>
  );
}

function PersonPeriods({ sheetId, person }: { sheetId: string; user: string; person: PersonView }) {
  const periods = usePeriods(sheetId);
  const people = usePeople(sheetId);
  const claims = useClaims(sheetId);
  const rates = useRates(sheetId);
  const floor = useSettings(sheetId).data?.floor;
  const late = useLate(sheetId);
  return (
    <>
      {(periods.data ?? []).map((p) => (
        <Fragment key={p.id}>
          <td data-testid={`person-period-${p.name}-due-total`}>
            {personPeriodDueTotal(p, person, people.data, claims.data, rates.data, floor, late)}
          </td>
          <td data-testid={`person-period-${p.name}-carried`}>
            {personPeriodCarried(p, periods.data, person, claims.data, rates.data, floor, late)}
          </td>
        </Fragment>
      ))}
    </>
  );
}

export const contributions = [
  PersonHead.fill({ order: 22, Component: PeriodsHead }),
  PersonCells.fill({ order: 22, Component: PersonPeriods }),
];
