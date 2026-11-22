import { useEffect, useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/submitOnce';
import { PeopleTools } from '../../slots/defs/personRow';
import { claimsRootKey, useLastSettleBatch } from './claims';
import { dueKey } from '../due/due';
import { peopleKey } from '../people/people';
import { clearSelectedClaims, useSelectedClaims } from './selection';

type Result = { settled: number; refused: number };

/** Settles the selected claims together (a claim that goes PENDING counts as settled), and shows how many were settled and refused. */
function BulkSettle({ user, sheet }: { user: string; sheet: string }) {
  const queryClient = useQueryClient();
  const selected = useSelectedClaims();
  const [result, setResult] = useState<Result | null>(null);
  const [error, setError] = useState('');
  const once = useSubmitOnce();
  const lastBatch = useLastSettleBatch(sheet);

  // a selection belongs to the sheet it was made on
  useEffect(() => {
    clearSelectedClaims();
    setResult(null);
    setError('');
  }, [sheet]);

  const settle = useMutation({
    onSettled: once.release,
    mutationFn: (ids: number[]) =>
      postJson<Result>(`/api/sheets/${encodeURIComponent(sheet)}/claims/bulk-settle`, { user, ids }),
    onSuccess: async (r) => {
      clearSelectedClaims();
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: claimsRootKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: dueKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: peopleKey(sheet) }),
      ]);
      setResult(r);
    },
    onError: () => setError('The selected claims could not be settled.'),
  });

  const press = () => {
    setResult(null);
    setError('');
    if (!once.take()) return;
    settle.mutate([...selected]);
  };

  return (
    <div>
      <button type="button" data-testid="bulk-settle" disabled={settle.isPending} onClick={press}>
        Settle selected claims
      </button>{' '}
      Last batch: <span data-testid="bulk-settle-batch">{lastBatch.data?.batch ?? ''}</span>
      {result && (
        <>
          {' '}
          Settled <span data-testid="bulk-settled">{result.settled}</span>, refused{' '}
          <span data-testid="bulk-settle-refused">{result.refused}</span>
        </>
      )}
      {error && (
        <p role="alert" data-testid="bulk-settle-error">
          {error}
        </p>
      )}
    </div>
  );
}

export const contribution = PeopleTools.fill({ order: 40, Component: BulkSettle });
