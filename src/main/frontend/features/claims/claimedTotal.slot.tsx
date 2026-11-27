import { HomeMain } from '../../slots/defs/homeMain';
import { sumAmounts, useClaims } from './claims';

// The sheet's claimed-total: everyone's claims added up.
function ClaimedTotal() {
  const claims = useClaims();
  return (
    <section data-testid="rollup">
      Claimed total <strong data-testid="rollup-claimed-total">{sumAmounts(claims.data ?? [])}</strong>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 20, Component: ClaimedTotal });
