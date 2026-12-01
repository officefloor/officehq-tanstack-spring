import { useSubmitOnce } from '../../query/useSubmitOnce';
import { SheetView } from '../../slots/defs/sheetView';
import { clearClaimSelection, useClaimSelection } from './useClaimSelection';
import { useBulkOpen } from './useClaims';

/**
 * Opens every selected claim with one button and shows how many were opened and how many refused.
 * The counts are cleared as soon as the button is pressed again.
 */
function BulkOpen({ sheetId }: { sheetId: string }) {
  const selection = useClaimSelection(sheetId);
  const bulk = useBulkOpen(sheetId);
  const openOnce = useSubmitOnce(bulk);
  return (
    <section data-testid="bulk-open-bar">
      <button
        type="button"
        data-testid="bulk-open"
        disabled={bulk.isPending}
        onClick={() => openOnce([...selection], { onSuccess: () => clearClaimSelection(sheetId) })}
      >
        Open selected ({selection.size})
      </button>
      {bulk.isSuccess && (
        <>
          {' '}
          Opened <strong data-testid="bulk-opened">{bulk.data.opened}</strong>, refused{' '}
          <strong data-testid="bulk-refused">{bulk.data.refused}</strong>
        </>
      )}
      {bulk.isError && (
        <p role="alert" data-testid="bulk-open-error">
          The selected claims could not be opened.
        </p>
      )}
    </section>
  );
}

export const contribution = SheetView.fill({ order: 12, Component: BulkOpen });
