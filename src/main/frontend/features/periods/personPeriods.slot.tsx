import { PeopleHead, PersonCells } from '../../slots/defs/personRow';
import { useClaims } from '../claims/claims';
import { usePeople } from '../people/people';
import { format, useRates } from '../rates/rates';
import { useFloor, useLate } from '../settings/settings';
import { personPeriodDue, usePeriods } from './periods';
import { useFigures } from '../locale/locale';

// One column per period of the sheet: the person's due-total for it — the due of their counted claims dated in it,
// or once the period is closed the figure fixed for them then (0.00 for a person added after).
function PeriodHeads({ sheet }: { sheet: string }) {
  const periods = usePeriods(sheet);
  return (
    <>
      {(periods.data ?? []).map((p) => (
        <th key={p.id}>{p.name} due</th>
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
        <td key={p.id} data-testid={`person-period-${p.name}-due-total`}>
          {person ? fig(format(personPeriodDue(p, person, claims.data ?? [], rates.data, floor, late))) : ''}
        </td>
      ))}
    </>
  );
}

export const contributions = [
  PeopleHead.fill({ order: 18, Component: PeriodHeads }),
  PersonCells.fill({ order: 18, Component: PersonPeriods }),
];
