import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { SheetBody } from '../../slots/defs/sheetBody';
import { claimsKey } from './useClaims';
import { clearClaimSelection, useClaimSelection } from './useClaimSelection';

type Result = { opened: number; refused: number };

/**
 * Opens every ticked claim at once. Each that can be opened is opened and numbered in list order
 * (people in list order, newest claim first within a person); each that cannot is left as it is.
 * Shows how many were opened and how many refused; the counts go while the next press runs.
 */
function BulkOpen({ sheetId, user }: { sheetId: string; user: string }) {
  const selection = useClaimSelection(sheetId);
  const queryClient = useQueryClient();
  const [open, submit] = useSubmitOnce({
    mutationFn: (body: { ids: number[]; user: string }) =>
      postJson<Result>(`/api/sheets/${encodeURIComponent(sheetId)}/claims/open`, body),
    onSuccess: async () => {
      clearClaimSelection(sheetId);
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
    },
  });

  return (
    <p>
      <button
        type="button"
        data-testid="bulk-open"
        disabled={open.isPending}
        onClick={() => submit({ ids: [...selection], user })}
      >
        Open selected claims
      </button>
      {open.isSuccess && (
        <>
          {' '}Opened: <strong data-testid="bulk-opened">{open.data.opened}</strong>{' '}
          Refused: <strong data-testid="bulk-refused">{open.data.refused}</strong>
        </>
      )}
      {open.isError && <span role="alert" data-testid="bulk-open-error"> The claims could not be opened.</span>}
    </p>
  );
}

export const contribution = SheetBody.fill({ order: 21, Component: BulkOpen });
