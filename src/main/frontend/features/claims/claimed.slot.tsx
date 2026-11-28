import { PeopleHead, PersonCells } from '../../slots/defs/personRow';
import { total, useClaims } from './claims';

// A person's claimed: the sum of their counted (OPEN or SETTLED) claims' amounts.
function ClaimedHead() {
  return <th>Claimed</th>;
}

function Claimed({ sheet, personId }: { sheet: string; personId: number }) {
  const claims = useClaims(sheet);
  return <td data-testid="person-claimed">{total((claims.data ?? []).filter((c) => c.personId === personId))}</td>;
}

export const contributions = [
  PeopleHead.fill({ order: 10, Component: ClaimedHead }),
  PersonCells.fill({ order: 10, Component: Claimed }),
];
