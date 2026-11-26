import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSingleFlightMutation } from '../../api/useSingleFlightMutation';
import { SheetBody } from '../../slots/defs/sheetBody';
import { claimsKey } from './useClaims';
import { useClaimSelection } from './useClaimSelection';

type BulkOpenResult = { opened: number; refused: number };
type BulkSettleResult = { settled: number; refused: number };

// Bulk actions on the claims ticked in the list. Open opens each ticked claim that can be opened,
// numbered in list order (people in order, newest claim first within a person), leaves the rest as
// they are, and shows how many were opened and how many refused. Settle settles each ticked claim in
// list order by the rules of settling one (one sent to PENDING counts as settled), leaves the rest as
// they are, and shows how many were settled and how many refused. The counts go while each runs.
function BulkClaims({ sheetId, user }: { sheetId: string; user: string }) {
  const queryClient = useQueryClient();
  const { selected, clear } = useClaimSelection(sheetId);
  const open = useSingleFlightMutation({
    mutationFn: (ids: number[]) =>
      postJson<BulkOpenResult>(`/api/sheets/${encodeURIComponent(sheetId)}/claims/bulk-open`, { ids, user }),
    onSuccess: () => clear(),
    onSettled: () => queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] }),
  });
  const settle = useSingleFlightMutation({
    mutationFn: (ids: number[]) =>
      postJson<BulkSettleResult>(`/api/sheets/${encodeURIComponent(sheetId)}/claims/bulk-settle`, { ids, user }),
    onSuccess: () => clear(),
    onSettled: () => queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] }),
  });

  return (
    <section data-testid="bulk-claims">
      <h2>Selected claims</h2>
      <p>
        {selected.size} selected{' '}
        <button
          type="button"
          data-testid="bulk-open"
          disabled={open.isPending}
          onClick={() => {
            open.reset();
            open.mutate([...selected]);
          }}
        >
          Open selected
        </button>{' '}
        <button
          type="button"
          data-testid="bulk-settle"
          disabled={settle.isPending}
          onClick={() => {
            settle.reset();
            settle.mutate([...selected]);
          }}
        >
          Settle selected
        </button>
      </p>
      {open.isSuccess && (
        <p>
          Opened <span data-testid="bulk-opened">{open.data.opened}</span>, refused{' '}
          <span data-testid="bulk-refused">{open.data.refused}</span>.
        </p>
      )}
      {settle.isSuccess && (
        <p>
          Settled <span data-testid="bulk-settled">{settle.data.settled}</span>, refused{' '}
          <span data-testid="bulk-settle-refused">{settle.data.refused}</span>.
        </p>
      )}
      {settle.isError && (
        <p role="alert" data-testid="bulk-settle-error">
          The selected claims could not be settled.
        </p>
      )}
      {open.isError && (
        <p role="alert" data-testid="bulk-open-error">
          The selected claims could not be opened.
        </p>
      )}
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 12, Component: BulkClaims });
