import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { SheetMain } from '../../slots/defs/sheetMain';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { claimsKey } from '../claims/claims';
import { sheetKey, useSheet } from '../sheet/sheetToday';
import { useClaimSelection } from './selection';

type Result = { settled: number; refused: number };

/** Settles every selected claim that can be settled (in list order, each as its Settle button
 *  would; one sent to PENDING counts as settled), and shows how many were settled and refused.
 *  Beside the button: the number of the sheet's last batch (a bulk settle that settled at least one
 *  claim), or nothing when there has been none. */
function BulkSettle({ sheetId, user }: { sheetId: string; user: string }) {
  const { ids, clear } = useClaimSelection(sheetId);
  const [result, setResult] = useState<Result | null>(null);
  const [error, setError] = useState('');
  const queryClient = useQueryClient();
  const lastBatch = useSheet(sheetId, user).data?.lastSettleBatch ?? 0;
  const once = useSubmitOnce();
  const settle = useMutation({
    mutationFn: (selected: number[]) =>
      postJson<Result>(`/api/sheets/${encodeURIComponent(sheetId)}/claims/bulk-settle`, { user, ids: selected }),
    onSuccess: async (r) => {
      clear();
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
        queryClient.invalidateQueries({ queryKey: sheetKey(sheetId) }),
      ]);
      setResult(r);
    },
    onError: () => setError('The selected claims could not be settled.'),
  });
  return (
    <section data-testid="bulk-settle-actions">
      <button
        type="button"
        data-testid="bulk-settle"
        disabled={settle.isPending}
        onClick={() => {
          setError('');
          setResult(null);
          once(() => settle.mutateAsync(ids));
        }}
      >
        Settle selected ({ids.length})
      </button>{' '}
      Last batch: <span data-testid="bulk-settle-batch">{lastBatch > 0 ? lastBatch : ''}</span>
      {result && (
        <span>
          {' '}Settled <span data-testid="bulk-settled">{result.settled}</span>, refused{' '}
          <span data-testid="bulk-settle-refused">{result.refused}</span>
        </span>
      )}
      {error && (
        <span role="alert" data-testid="bulk-settle-error">
          {error}
        </span>
      )}
    </section>
  );
}

export const contribution = SheetMain.fill({ order: 16, Component: BulkSettle });
