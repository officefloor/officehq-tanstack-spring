import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { SheetBody } from '../../slots/defs/sheetBody';
import { useVoidReasons } from '../voidReasons/useVoidReasons';
import { clearClaimSelection, useClaimSelection } from './useClaimSelection';

type Result = { voided: number; refused: number };

/**
 * Voids every ticked claim at once, with the chosen reason (the select shows only while the sheet
 * has void reasons), each in list order (people in list order, newest claim first within a person)
 * by the rules of voiding one claim; one that cannot be voided is left as it is. Shows how many were
 * voided and how many refused; the counts go while the next press runs.
 */
function BulkVoid({ sheetId, user }: { sheetId: string; user: string }) {
  const selection = useClaimSelection(sheetId);
  const voidReasons = useVoidReasons(sheetId).data ?? [];
  const [reason, setReason] = useState('');
  const queryClient = useQueryClient();
  const [voiding, submit] = useSubmitOnce({
    mutationFn: (body: { ids: number[]; reason: string | null; user: string }) =>
      postJson<Result>(`/api/sheets/${encodeURIComponent(sheetId)}/claims/void`, body),
    onSuccess: async () => {
      clearClaimSelection(sheetId);
      // the claims and every figure that follows them
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });

  return (
    <p>
      {voidReasons.length > 0 && (
        <>
          <select
            data-testid="bulk-void-reason"
            aria-label="Reason to void selected claims"
            value={reason}
            onChange={(e) => { voiding.reset(); setReason(e.target.value); }}
          >
            <option value="">(no reason)</option>
            {voidReasons.map((r) => <option key={r.id} value={r.reason}>{r.reason}</option>)}
          </select>{' '}
        </>
      )}
      <button
        type="button"
        data-testid="bulk-void"
        disabled={voiding.isPending}
        onClick={() => submit({ ids: [...selection], reason: reason === '' ? null : reason, user })}
      >
        Void selected claims
      </button>
      {voiding.isSuccess && (
        <>
          {' '}Voided: <strong data-testid="bulk-voided">{voiding.data.voided}</strong>{' '}
          Refused: <strong data-testid="bulk-void-refused">{voiding.data.refused}</strong>
        </>
      )}
      {voiding.isError && <span role="alert" data-testid="bulk-void-error"> The claims could not be voided.</span>}
    </p>
  );
}

export const contribution = SheetBody.fill({ order: 22.8, Component: BulkVoid });
