import { SheetBody } from '../../slots/defs/sheetBody';
import { claimed, useClaims } from './useClaims';

// The sheet's claimed-total: everyone's claims added up.
function ClaimedTotal({ sheetId }: { sheetId: string; user: string }) {
  const claims = useClaims(sheetId);
  return (
    <section data-testid="claims-rollup">
      <p>
        Claimed total: <strong data-testid="rollup-claimed-total">{claimed(claims.data ?? [])}</strong>
      </p>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 20, Component: ClaimedTotal });
