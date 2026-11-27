import { HomeMain } from '../../slots/defs/homeMain';
import { usePeople } from '../people/people';
import { heldIds, sumAmounts, useClaims } from './claims';

// The sheet's claimed-total: everyone's claims that count added up (not the open ones of people on hold).
function ClaimedTotal() {
  const claims = useClaims();
  const people = usePeople();
  return (
    <section data-testid="rollup">
      Claimed total <strong data-testid="rollup-claimed-total">{sumAmounts(claims.data ?? [], heldIds(people.data ?? []))}</strong>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 20, Component: ClaimedTotal });
