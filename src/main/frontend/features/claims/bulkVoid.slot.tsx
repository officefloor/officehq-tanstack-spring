import { useEffect, useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { useSingleMutation } from '../../query/useSingleMutation';
import { HomeMain } from '../../slots/defs/homeMain';
import { useCurrentUser, useSheetId } from '../session/session';
import { useSheet, sheetKey } from '../sheet/sheetQuery';
import { useVoidReasons } from '../voidReasons/voidReasonsQuery';
import { bulkVoid } from './claimsQuery';
import { clearSelectedClaims, useSelectedClaims } from './claimSelection';

// "Void selected": voids every ticked claim, in list order, by the rules of voiding one claim from its
// row (with the reason chosen from the sheet's list, when it has one), and shows how many were voided
// and how many were refused. The counts are cleared while a new press runs.
function BulkVoid() {
  const [user] = useCurrentUser();
  const [sheetId] = useSheetId();
  const sheet = useSheet(sheetId, user);
  const voidReasons = useVoidReasons(sheetId, user);
  const queryClient = useQueryClient();
  const selected = useSelectedClaims();
  const [reason, setReason] = useState('');
  const [result, setResult] = useState<{ voided: number; refused: number } | null>(null);
  const [error, setError] = useState('');
  useEffect(() => {
    setReason('');
    setResult(null);
    setError('');
  }, [sheetId]);

  const run = useSingleMutation({
    mutationFn: ({ ids, why }: { ids: number[]; why: string }) => bulkVoid(sheetId, ids, why, user),
    onSuccess: async (r) => {
      // Voiding changes claims, people's dues and every total: re-read the sheet's data.
      await queryClient.invalidateQueries({ queryKey: sheetKey(sheetId) });
      clearSelectedClaims();
      setReason('');
      setResult(r);
    },
    onError: () => setError('The selected claims could not be voided.'),
  });

  if (!user || !sheet.data) return null;
  const reasons = voidReasons.data ?? [];

  return (
    <section data-testid="bulk-void-panel">
      {reasons.length > 0 && (
        <>
          <select
            data-testid="bulk-void-reason"
            aria-label="Void selected with reason"
            value={reason}
            onChange={(e) => {
              setReason(e.target.value);
              setError('');
            }}
          >
            <option value="">Void reason…</option>
            {reasons.map((v) => (
              <option key={v.id} value={v.reason}>
                {v.reason}
              </option>
            ))}
          </select>{' '}
        </>
      )}
      <button
        type="button"
        data-testid="bulk-void"
        disabled={run.isPending}
        onClick={() => {
          setResult(null);
          setError('');
          run.mutate({ ids: [...selected], why: reason });
        }}
      >
        Void selected ({selected.size})
      </button>{' '}
      {result && (
        <>
          Voided <span data-testid="bulk-voided">{result.voided}</span>, refused{' '}
          <span data-testid="bulk-void-refused">{result.refused}</span>
        </>
      )}
      {error && (
        <span data-testid="bulk-void-error" role="alert">
          {error}
        </span>
      )}
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 17.7, Component: BulkVoid });
