import { useState } from 'react';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { SheetView } from '../../slots/defs/sheetView';
import { usePeople } from '../people/usePeople';
import { clearClaimSelection, useClaimSelection } from './useClaimSelection';
import { useBulkReassign } from './useClaims';

/**
 * Moves every selected claim to the chosen person with one button and shows how many were moved
 * and how many refused. The counts are cleared as soon as the button is pressed again.
 */
function BulkReassign({ sheetId }: { sheetId: string }) {
  const selection = useClaimSelection(sheetId);
  const people = usePeople(sheetId).data ?? [];
  const [to, setTo] = useState('');
  const bulk = useBulkReassign(sheetId);
  const reassignOnce = useSubmitOnce(bulk);
  return (
    <section data-testid="bulk-reassign-bar">
      <select
        data-testid="bulk-reassign-to"
        aria-label="Move selected to"
        value={to}
        onChange={(e) => {
          setTo(e.target.value);
          bulk.reset();
        }}
      >
        <option value="">move selected to…</option>
        {people.map((p) => (
          <option key={p.id} value={String(p.id)}>
            {p.name}
          </option>
        ))}
      </select>{' '}
      <button
        type="button"
        data-testid="bulk-reassign"
        disabled={bulk.isPending || to === ''}
        onClick={() =>
          reassignOnce(
            { claimIds: [...selection], personId: Number(to) },
            { onSuccess: () => clearClaimSelection(sheetId) },
          )
        }
      >
        Move selected ({selection.size})
      </button>
      {bulk.isSuccess && (
        <>
          {' '}
          Moved <strong data-testid="bulk-reassigned">{bulk.data.reassigned}</strong>, refused{' '}
          <strong data-testid="bulk-reassign-refused">{bulk.data.refused}</strong>
        </>
      )}
      {bulk.isError && (
        <p role="alert" data-testid="bulk-reassign-error">
          The selected claims could not be moved.
        </p>
      )}
    </section>
  );
}

export const contribution = SheetView.fill({ order: 13.5, Component: BulkReassign });
