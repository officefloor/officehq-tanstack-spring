import { useSubmitOnce } from '../../query/useSubmitOnce';
import { SheetView } from '../../slots/defs/sheetView';
import { clearClaimSelection, useClaimSelection } from './useClaimSelection';
import { useBulkSettle } from './useClaims';

/**
 * Settles every selected claim with one button and shows how many were settled (or made PENDING)
 * and how many refused. The counts are cleared as soon as the button is pressed again.
 */
function BulkSettle({ sheetId }: { sheetId: string }) {
  const selection = useClaimSelection(sheetId);
  const bulk = useBulkSettle(sheetId);
  const settleOnce = useSubmitOnce(bulk);
  return (
    <section data-testid="bulk-settle-bar">
      <button
        type="button"
        data-testid="bulk-settle"
        disabled={bulk.isPending}
        onClick={() => settleOnce([...selection], { onSuccess: () => clearClaimSelection(sheetId) })}
      >
        Settle selected ({selection.size})
      </button>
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
