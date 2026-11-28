import { PeopleHead, PersonCells } from '../../slots/defs/personRow';
import { useClaims } from '../claims/claims';
import { usePeople } from '../people/people';
import { useSheetToday } from '../sheet/today';
import { isActive } from './active';

function ActiveHead() {
  return <th>Active</th>;
}

// Whether the person is active: an OPEN or PENDING claim that counts, dated within the 30 days up to the sheet's today.
function PersonActive({ sheet, personId }: { sheet: string; personId: number }) {
  const person = usePeople(sheet).data?.find((p) => p.id === personId);
  const claims = useClaims(sheet).data ?? [];
  const today = useSheetToday(sheet);
  return <td data-testid="person-active">{person && isActive(person, claims, today) ? 'yes' : 'no'}</td>;
}

export const contributions = [
  PeopleHead.fill({ order: 19, Component: ActiveHead }),
  PersonCells.fill({ order: 19, Component: PersonActive }),
];
