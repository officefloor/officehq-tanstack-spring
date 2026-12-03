import { useState } from 'react';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { SheetView } from '../../slots/defs/sheetView';
import { clearClaimSelection, useClaimSelection } from './useClaimSelection';
import { useBulkRedate } from './useClaims';

/**
 * Re-dates every selected claim to the date entered, with one button, and shows how many were
 * re-dated and how many refused. The counts are cleared as soon as the button is pressed again.
 */
function BulkRedate({ sheetId }: { sheetId: string }) {
  const selection = useClaimSelection(sheetId);
  const [date, setDate] = useState('');
  const bulk = useBulkRedate(sheetId);
  const redateOnce = useSubmitOnce(bulk);
  return (
    <section data-testid="bulk-redate-bar">
      <input
        data-testid="bulk-redate-date"
        aria-label="Re-date selected to"
        placeholder="new date yyyy-mm-dd"
        value={date}
        onChange={(e) => {
          setDate(e.target.value);
          bulk.reset();
        }}
      />{' '}
      <button
        type="button"
        data-testid="bulk-redate"
        disabled={bulk.isPending}
        onClick={() =>
          redateOnce({ claimIds: [...selection], date }, { onSuccess: () => clearClaimSelection(sheetId) })
        }
      >
        Re-date selected ({selection.size})
      </button>
      {bulk.isSuccess && (
        <>
          {' '}
          Re-dated <strong data-testid="bulk-redated">{bulk.data.redated}</strong>, refused{' '}
          <strong data-testid="bulk-redate-refused">{bulk.data.refused}</strong>
        </>
      )}
      {bulk.isError && (
        <p role="alert" data-testid="bulk-redate-error">
          The selected claims could not be re-dated.
        </p>
      )}
    </section>
  );
}

export const contribution = SheetView.fill({ order: 13.6, Component: BulkRedate });
