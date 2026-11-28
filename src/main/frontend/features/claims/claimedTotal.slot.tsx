import { HomeMain } from '../../slots/defs/homeMain';
import { usePeople } from '../people/people';
import { retiredIds, sumAmounts, useClaims } from './claims';
import { useFig } from '../locale/locale';

// The sheet's claimed-total: everyone's claims that count added up (a hold does not take a claim out; retirement does).
function ClaimedTotal() {
  const fig = useFig();
  const claims = useClaims();
  const people = usePeople();
  return (
    <section data-testid="rollup">
      Claimed total <strong data-testid="rollup-claimed-total">{fig(sumAmounts(claims.data ?? [], retiredIds(people.data ?? [])))}</strong>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 20, Component: ClaimedTotal });
