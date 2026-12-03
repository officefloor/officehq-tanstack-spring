import { useState } from 'react';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { SheetView } from '../../slots/defs/sheetView';
import { useVoidReasons } from '../voidreasons/useVoidReasons';
import { clearClaimSelection, useClaimSelection } from './useClaimSelection';
import { useBulkVoid } from './useClaims';

/**
 * Voids every selected claim with one button, each in list order exactly as its row's void would,
 * with the reason chosen (offered while the sheet has void reasons), and shows how many were voided
 * and how many refused. The counts are cleared as soon as the button is pressed again.
 */
function BulkVoid({ sheetId }: { sheetId: string }) {
  const selection = useClaimSelection(sheetId);
  const reasons = useVoidReasons(sheetId).data ?? [];
  const [reason, setReason] = useState('');
  const bulk = useBulkVoid(sheetId);
  const voidOnce = useSubmitOnce(bulk);
  return (
    <section data-testid="bulk-void-bar">
      {reasons.length > 0 && (
        <>
          <select
            data-testid="bulk-void-reason"
            aria-label="Void reason for the selected claims"
            value={reason}
            onChange={(e) => {
              setReason(e.target.value);
              bulk.reset();
            }}
          >
            <option value="">(void reason)</option>
            {reasons.map((r) => (
              <option key={r.reason} value={r.reason}>
                {r.reason}
              </option>
            ))}
          </select>{' '}
        </>
      )}
      <button
        type="button"
        data-testid="bulk-void"
        disabled={bulk.isPending}
        onClick={() =>
          voidOnce({ claimIds: [...selection], reason }, { onSuccess: () => clearClaimSelection(sheetId) })
        }
      >
        Void selected ({selection.size})
      </button>
      {bulk.isSuccess && (
        <>
          {' '}
          Voided <strong data-testid="bulk-voided">{bulk.data.voided}</strong>, refused{' '}
          <strong data-testid="bulk-void-refused">{bulk.data.refused}</strong>
        </>
      )}
      {bulk.isError && (
        <p role="alert" data-testid="bulk-void-error">
          The selected claims could not be voided.
        </p>
      )}
    </section>
  );
}

export const contribution = SheetView.fill({ order: 13.65, Component: BulkVoid });
