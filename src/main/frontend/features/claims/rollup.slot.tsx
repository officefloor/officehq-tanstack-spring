import { SheetView } from '../../slots/defs/sheetView';
import { usePeople } from '../people/usePeople';
import { claimed, heldIdsOf, useClaims } from './useClaims';
import { Fig } from '../locale/Fig';

/** The sheet's claimed-total: everyone's claimed added up. */
function ClaimedTotal({ sheetId }: { sheetId: string }) {
  const claims = useClaims(sheetId);
  const heldIds = heldIdsOf(usePeople(sheetId).data ?? []);
  return (
    <p>
      Claimed total: <strong data-testid="rollup-claimed-total"><Fig v={claimed(claims.data ?? [], heldIds)} /></strong>
    </p>
  );
}

export const contribution = SheetView.fill({ order: 20, Component: ClaimedTotal });
