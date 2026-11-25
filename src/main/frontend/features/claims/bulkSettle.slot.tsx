import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { SheetBody } from '../../slots/defs/sheetBody';
import { useSheet } from '../sheet/useSheet';
import { clearClaimSelection, useClaimSelection } from './useClaimSelection';

type Result = { settled: number; refused: number };

/**
 * Settles every ticked claim at once, each in list order (people in list order, newest claim first
 * within a person) by the rules of settling one claim; one a clerk's settle makes PENDING counts as
 * settled, one that cannot be settled is left as it is. Shows how many were settled and how many
 * refused; the counts go while the next press runs. Beside the button, the number of the sheet's
 * last settle batch (a bulk settle that settled at least one claim), or nothing before the first.
 */
function BulkSettle({ sheetId, user }: { sheetId: string; user: string }) {
  const selection = useClaimSelection(sheetId);
  const queryClient = useQueryClient();
  const sheet = useSheet(sheetId);
  const [settle, submit] = useSubmitOnce({
    mutationFn: (body: { ids: number[]; user: string }) =>
      postJson<Result>(`/api/sheets/${encodeURIComponent(sheetId)}/claims/settle`, body),
    onSuccess: async () => {
      clearClaimSelection(sheetId);
      // the sheet (its last batch) and everything under it, its claims among them
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });

  return (
    <p>
      <button
        type="button"
        data-testid="bulk-settle"
        disabled={settle.isPending}
        onClick={() => submit({ ids: [...selection], user })}
      >
        Settle selected claims
      </button>
      {' '}Last batch: <strong data-testid="bulk-settle-batch">{sheet.data?.lastSettleBatch ?? ''}</strong>
      {settle.isSuccess && (
        <>
          {' '}Settled: <strong data-testid="bulk-settled">{settle.data.settled}</strong>{' '}
          Refused: <strong data-testid="bulk-settle-refused">{settle.data.refused}</strong>
        </>
      )}
      {settle.isError && <span role="alert" data-testid="bulk-settle-error"> The claims could not be settled.</span>}
    </p>
  );
}

export const contribution = SheetBody.fill({ order: 22, Component: BulkSettle });
