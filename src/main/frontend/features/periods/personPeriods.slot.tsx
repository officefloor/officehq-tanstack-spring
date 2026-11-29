import { Fragment } from 'react';
import { PeopleHead, PersonCells } from '../../slots/defs/personRow';
import { useClaims } from '../claims/claims';
import { usePeople } from '../people/people';
import { format, useRates } from '../rates/rates';
import { useFloor, useLate } from '../settings/settings';
import { personPeriodCarried, personPeriodDue, usePeriods } from './periods';
import { useFigures } from '../locale/locale';

// One column per period of the sheet: the person's due-total for it — the due of their counted claims dated in it,
// or once the period is closed the figure fixed for them then (0.00 for a person added after); and beside it the
// figure carried into it — their still OPEN or PENDING claims belonging to earlier periods.
function PeriodHeads({ sheet }: { sheet: string }) {
  const periods = usePeriods(sheet);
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

function PersonPeriods({ sheet, personId }: { sheet: string; personId: number }) {
  const fig = useFigures();
  const periods = usePeriods(sheet);
  const people = usePeople(sheet);
  const claims = useClaims(sheet);
  const rates = useRates(sheet);
  const floor = useFloor(sheet);
  const late = useLate(sheet);
  const person = people.data?.find((p) => p.id === personId);
  return (
    <>
      {(periods.data ?? []).map((p) => (
        <Fragment key={p.id}>
          <td data-testid={`person-period-${p.name}-due-total`}>
            {person ? fig(format(personPeriodDue(p, person, claims.data ?? [], rates.data, floor, late))) : ''}
          </td>
          <td data-testid={`person-period-${p.name}-carried`}>
            {person
              ? fig(format(personPeriodCarried(p, periods.data ?? [], person, claims.data ?? [], rates.data, floor, late)))
              : ''}
          </td>
        </Fragment>
      ))}
    </>
  );
}

export const contributions = [
  PeopleHead.fill({ order: 18, Component: PeriodHeads }),
  PersonCells.fill({ order: 18, Component: PersonPeriods }),
];
