import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { HomePage } from '../../slots/defs/homePage';
import { useSheetView } from '../sheet/today';
import { clearSelection, useSelection } from './bulkOpen.slot';

type Result = { settled: number; refused: number };

// Settles every selected claim by the rules of settling one, in list order (people in list order, a
// person's claims newest first), as the signed-in user; one that goes to PENDING counts as settled,
// if any cannot be settled, none is. Shows how many were settled and how many refused;
// the counts are cleared while a new press runs. Beside it, the number of the sheet's last batch (a bulk settle that
// settled its claims), or nothing when there has been none. All or nothing: if any selected claim cannot be
// settled, none is and every one counts as refused.
function BulkSettle({ sheet }: { sheet: string }) {
  const qc = useQueryClient();
  const ids = useSelection(sheet);
  const once = useSubmitOnce();
  const lastBatch = useSheetView(sheet).data?.lastSettleBatch;
  const run = useMutation({
    mutationFn: (claimIds: number[]) =>
      postJson<Result>(`/api/sheets/${encodeURIComponent(sheet)}/claims/bulk-settle`, { ids: claimIds }),
    onSuccess: async () => {
      clearSelection(sheet);
      await qc.invalidateQueries({ queryKey: ['sheet', sheet] });
    },
  });

  return (
    <p>
      <button
        type="button"
        data-testid="bulk-settle"
        disabled={run.isPending}
        onClick={() =>
          once(() => {
            run.reset();
            return run.mutateAsync([...ids]);
          })
        }
      >
        Settle selected claims ({ids.size})
      </button>
      {' '}Last batch: <strong data-testid="bulk-settle-batch">{lastBatch ?? ''}</strong>
      {run.isSuccess && (
        <>
          {' '}Settled: <strong data-testid="bulk-settled">{run.data.settled}</strong>
          {' '}Refused: <strong data-testid="bulk-settle-refused">{run.data.refused}</strong>
        </>
      )}
      {run.isError && (
        <span data-testid="bulk-settle-error" role="alert">
          {' '}The selected claims could not be settled; try again.
        </span>
      )}
    </p>
  );
}

export const contribution = HomePage.fill({ order: 17, Component: BulkSettle });
