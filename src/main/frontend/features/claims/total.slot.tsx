import { SheetPanels } from '../../slots/defs/sheetPanels';
import { useClaimSummary } from './claims';

/** The sheet's claimed-total: everyone's claimed added up. */
function ClaimedTotal({ sheet }: { user: string; sheet: string }) {
  const summary = useClaimSummary(sheet);
  return (
    <p>
      Claimed total: <strong data-testid="rollup-claimed-total">{summary.data?.total ?? ''}</strong>
    </p>
  );
}

export const contribution = SheetPanels.fill({ order: 20, Component: ClaimedTotal });
