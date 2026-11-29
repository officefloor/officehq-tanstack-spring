import { PeopleHead, PersonCells } from '../../slots/defs/personRow';
import { heldIds, usePeople } from '../people/people';
import { total, useClaims } from './claims';
import { useFigures } from '../locale/locale';

// A person's claimed: the sum of their counted (OPEN or SETTLED) claims' amounts, leaving out corrections; an open one dated within a hold of theirs does not count.
function ClaimedHead() {
  return <th>Claimed</th>;
}

function Claimed({ sheet, personId }: { sheet: string; personId: number }) {
  const fig = useFigures();
  const claims = useClaims(sheet);
  const people = usePeople(sheet);
  const mine = (claims.data ?? []).filter((c) => c.personId === personId);
  return <td data-testid="person-claimed">{fig(total(mine, heldIds(people.data)))}</td>;
}

export const contributions = [
  PeopleHead.fill({ order: 10, Component: ClaimedHead }),
  PersonCells.fill({ order: 10, Component: Claimed }),
];
