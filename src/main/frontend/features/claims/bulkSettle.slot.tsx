import { useSubmitOnce } from '../../query/useSubmitOnce';
import { SheetView } from '../../slots/defs/sheetView';
import { useSheetInfo } from '../sheet/useSheet';
import { clearClaimSelection, useClaimSelection } from './useClaimSelection';
import { useBulkSettle } from './useClaims';

/**
 * Settles every selected claim with one button and shows how many were settled (or made PENDING)
 * and how many refused, and beside it the number of the sheet's last batch (a press that settled
 * at least one claim), nothing when none. The counts are cleared as soon as the button is pressed again.
 */
function BulkSettle({ sheetId }: { sheetId: string }) {
  const selection = useClaimSelection(sheetId);
  const bulk = useBulkSettle(sheetId);
  const settleOnce = useSubmitOnce(bulk);
  const lastBatch = useSheetInfo(sheetId).data?.lastSettleBatch ?? null;
  return (
    <section data-testid="bulk-settle-bar">
      <button
        type="button"
        data-testid="bulk-settle"
        disabled={bulk.isPending}
        onClick={() => settleOnce([...selection], { onSuccess: () => clearClaimSelection(sheetId) })}
      >
        Settle selected ({selection.size})
      </button>{' '}
      last batch <strong data-testid="bulk-settle-batch">{lastBatch ?? ''}</strong>
      {bulk.isSuccess && (
        <>
          {' '}
          Settled <strong data-testid="bulk-settled">{bulk.data.settled}</strong>, refused{' '}
          <strong data-testid="bulk-settle-refused">{bulk.data.refused}</strong>
        </>
      )}
      {bulk.isError && (
        <p role="alert" data-testid="bulk-settle-error">
          The selected claims could not be settled.
        </p>
      )}
    </section>
  );
}

export const contribution = SheetView.fill({ order: 13, Component: BulkSettle });
