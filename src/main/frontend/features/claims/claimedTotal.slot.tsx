import { HomeMain } from '../../slots/defs/homeMain';
import { usePeople } from '../people/people';
import { heldIds, sumAmounts, useClaims } from './claims';
import { useFig } from '../locale/locale';

// The sheet's claimed-total: everyone's claims that count added up (not the open ones of people on hold).
function ClaimedTotal() {
  const fig = useFig();
  const claims = useClaims();
  const people = usePeople();
  return (
    <section data-testid="rollup">
      Claimed total <strong data-testid="rollup-claimed-total">{fig(sumAmounts(claims.data ?? [], heldIds(people.data ?? [])))}</strong>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 20, Component: ClaimedTotal });
