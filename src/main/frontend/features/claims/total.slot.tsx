import { HomePage } from '../../slots/defs/homePage';
import { heldIds, usePeople } from '../people/people';
import { total, useClaims } from './claims';

// The sheet's claimed-total: everyone's claimed added up (OPEN and SETTLED claims only, corrections left out).
function ClaimedTotal({ sheet }: { sheet: string }) {
  const claims = useClaims(sheet);
  const people = usePeople(sheet);
  return (
    <p>
      Claimed total: <strong data-testid="rollup-claimed-total">{total(claims.data ?? [], heldIds(people.data))}</strong>
    </p>
  );
}

export const contribution = HomePage.fill({ order: 30, Component: ClaimedTotal });
