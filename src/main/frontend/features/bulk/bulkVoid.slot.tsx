import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { SheetMain } from '../../slots/defs/sheetMain';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { claimsKey } from '../claims/claims';
import { peopleKey } from '../people/people';
import { sheetKey } from '../sheet/sheetToday';
import { useVoidReasons } from '../voidreasons/voidReasons';
import { useClaimSelection } from './selection';

type Result = { voided: number; refused: number };

/** Voids every selected claim that can be voided (in list order, each as its Void button would,
 *  with the chosen reason when the sheet has void reasons), and shows how many were voided and how
 *  many refused. */
function BulkVoid({ sheetId, user }: { sheetId: string; user: string }) {
  const { ids, clear } = useClaimSelection(sheetId);
  const reasons = useVoidReasons(sheetId).data ?? [];
  const [reason, setReason] = useState('');
  const [result, setResult] = useState<Result | null>(null);
  const [error, setError] = useState('');
  const queryClient = useQueryClient();
  const once = useSubmitOnce();
  const voidAll = useMutation({
    mutationFn: (v: { selected: number[]; reason: string | null }) =>
      postJson<Result>(`/api/sheets/${encodeURIComponent(sheetId)}/claims/bulk-void`, {
        user,
        ids: v.selected,
        reason: v.reason,
      }),
    onSuccess: async (r) => {
      clear();
      setReason('');
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
        queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) }),
        queryClient.invalidateQueries({ queryKey: sheetKey(sheetId) }),
      ]);
      setResult(r);
    },
    onError: () => setError('The selected claims could not be voided.'),
  });
  return (
    <section data-testid="bulk-void-actions">
      {reasons.length > 0 && (
        <>
          <select
            aria-label="Void reason for selected"
            data-testid="bulk-void-reason"
            value={reason}
            onChange={(e) => {
              setReason(e.target.value);
              setError('');
            }}
          >
            <option value="">Void reason…</option>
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
        disabled={voidAll.isPending}
        onClick={() => {
          setError('');
          setResult(null);
          once(() => voidAll.mutateAsync({ selected: ids, reason: reason === '' ? null : reason }));
        }}
      >
        Void selected ({ids.length})
      </button>
      {result && (
        <span>
          {' '}Voided <span data-testid="bulk-voided">{result.voided}</span>, refused{' '}
          <span data-testid="bulk-void-refused">{result.refused}</span>
        </span>
      )}
      {error && (
        <span role="alert" data-testid="bulk-void-error">
          {error}
        </span>
      )}
    </section>
  );
}

export const contribution = SheetMain.fill({ order: 17.75, Component: BulkVoid });
