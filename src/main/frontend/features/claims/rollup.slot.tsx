import { SheetView } from '../../slots/defs/sheetView';
import { claimed, useClaims } from './useClaims';

/** The sheet's claimed-total: everyone's claimed added up. */
function ClaimedTotal({ sheetId }: { sheetId: string }) {
  const claims = useClaims(sheetId);
  return (
    <p>
      Claimed total: <strong data-testid="rollup-claimed-total">{claimed(claims.data ?? [])}</strong>
    </p>
  );
}

export const contribution = SheetView.fill({ order: 20, Component: ClaimedTotal });
