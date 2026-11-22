import { useEffect, useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/submitOnce';
import { PeopleTools } from '../../slots/defs/personRow';
import { claimsRootKey } from './claims';
import { dueKey } from '../due/due';
import { peopleKey } from '../people/people';
import { useVoidReasons } from '../voidreasons/voidReasons';
import { clearSelectedClaims, useSelectedClaims } from './selection';

type Result = { voided: number; refused: number };

/**
 * Voids the selected claims together, each as its row's void does (with the reason chosen, when the
 * sheet has void reasons), and shows how many were voided and refused.
 */
function BulkVoid({ user, sheet }: { user: string; sheet: string }) {
  const queryClient = useQueryClient();
  const selected = useSelectedClaims();
  const voidReasons = useVoidReasons(sheet);
  const [reason, setReason] = useState('');
  const [result, setResult] = useState<Result | null>(null);
  const [error, setError] = useState('');
  const once = useSubmitOnce();

  // a selection belongs to the sheet it was made on
  useEffect(() => {
    clearSelectedClaims();
    setReason('');
    setResult(null);
    setError('');
  }, [sheet]);

  const voidClaims = useMutation({
    onSettled: once.release,
    mutationFn: (body: { ids: number[]; reason: string | null }) =>
      postJson<Result>(`/api/sheets/${encodeURIComponent(sheet)}/claims/bulk-void`, { user, ...body }),
    onSuccess: async (r) => {
      clearSelectedClaims();
      setReason('');
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: claimsRootKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: dueKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: peopleKey(sheet) }),
      ]);
      setResult(r);
    },
    onError: () => setError('The selected claims could not be voided.'),
  });

  const press = () => {
    setResult(null);
    setError('');
    if (!once.take()) return;
    voidClaims.mutate({ ids: [...selected], reason: reason === '' ? null : reason });
  };

  const listed = voidReasons.data ?? [];

  return (
    <div>
      {listed.length > 0 && (
        <>
          <select
            data-testid="bulk-void-reason"
            aria-label="Void reason for the selected claims"
            value={reason}
            onChange={(e) => {
              setReason(e.target.value);
              setError('');
            }}
          >
            <option value="">Void reason…</option>
            {listed.map((r) => (
              <option key={r} value={r}>
                {r}
              </option>
            ))}
          </select>{' '}
        </>
      )}
      <button type="button" data-testid="bulk-void" disabled={voidClaims.isPending} onClick={press}>
        Void selected claims
      </button>
      {result && (
        <>
          {' '}
          Voided <span data-testid="bulk-voided">{result.voided}</span>, refused{' '}
          <span data-testid="bulk-void-refused">{result.refused}</span>
        </>
      )}
      {error && (
        <p role="alert" data-testid="bulk-void-error">
          {error}
        </p>
      )}
    </div>
  );
}

export const contribution = PeopleTools.fill({ order: 41, Component: BulkVoid });
