import { useEffect, useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { useSingleMutation } from '../../query/useSingleMutation';
import { HomeMain } from '../../slots/defs/homeMain';
import { useCurrentUser, useSheetId } from '../session/session';
import { useSheet, sheetKey } from '../sheet/sheetQuery';
import { bulkSettle } from './claimsQuery';
import { clearSelectedClaims, useSelectedClaims } from './claimSelection';

// "Settle selected": settles every ticked claim, all or nothing, in list order, by the rules of
// settling one claim (a claim that goes PENDING counts as settled); if any one is refused, none is
// settled and all count as refused. Shows how many settled and how many were refused. The counts are cleared while a new press runs.
function BulkSettle() {
  const [user] = useCurrentUser();
  const [sheetId] = useSheetId();
  const sheet = useSheet(sheetId, user);
  const queryClient = useQueryClient();
  const selected = useSelectedClaims();
  const [result, setResult] = useState<{ settled: number; refused: number } | null>(null);
  const [error, setError] = useState('');
  useEffect(() => {
    setResult(null);
    setError('');
  }, [sheetId]);

  const run = useSingleMutation({
    mutationFn: (ids: number[]) => bulkSettle(sheetId, ids, user),
    onSuccess: async (r) => {
      // Settling changes claims, dues and every total: re-read the sheet's data.
      await queryClient.invalidateQueries({ queryKey: sheetKey(sheetId) });
      clearSelectedClaims();
      setResult(r);
    },
    onError: () => setError('The selected claims could not be settled.'),
  });

  if (!user || !sheet.data) return null;

  return (
    <section data-testid="bulk-settle-panel">
      <button
        type="button"
        data-testid="bulk-settle"
        disabled={run.isPending}
        onClick={() => {
          setResult(null);
          setError('');
          run.mutate([...selected]);
        }}
      >
        Settle selected ({selected.size})
      </button>{' '}
      Last batch: <span data-testid="bulk-settle-batch">{sheet.data.lastBatch ?? ''}</span>{' '}
      {result && (
        <>
          Settled <span data-testid="bulk-settled">{result.settled}</span>, refused{' '}
          <span data-testid="bulk-settle-refused">{result.refused}</span>
        </>
      )}
      {error && (
        <span data-testid="bulk-settle-error" role="alert">
          {error}
        </span>
      )}
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 16, Component: BulkSettle });
