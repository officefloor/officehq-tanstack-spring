import { HomeMain } from '../../slots/defs/homeMain';
import { claimed, useClaims } from './claims';

// The sheet's claimed-total: everyone's claims added up.
function ClaimsRollup({ sheetId }: { sheetId: string }) {
  const claims = useClaims(sheetId);
  return (
    <section data-testid="rollup">
      <p>
        Claimed total: <strong data-testid="rollup-claimed-total">{claimed(claims.data ?? [])}</strong>
      </p>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 20, Component: ClaimsRollup });
