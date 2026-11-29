import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { HomePage } from '../../slots/defs/homePage';
import { clearSelection, useSelection } from './bulkOpen.slot';
import { useVoidReasons } from './claims';

type Result = { voided: number; refused: number };

// Voids every selected claim that can be voided, in list order (people in list order, a person's
// claims newest first), each exactly as the row's void does, with the reason chosen beside it (the
// select shows while the sheet has void reasons). Shows how many were voided and how many refused;
// the counts are cleared while a new press runs.
function BulkVoid({ sheet }: { sheet: string }) {
  const qc = useQueryClient();
  const ids = useSelection(sheet);
  const once = useSubmitOnce();
  const reasons = useVoidReasons(sheet).data ?? [];
  const [reason, setReason] = useState('');
  const run = useMutation({
    mutationFn: (v: { ids: number[]; reason: string }) =>
      postJson<Result>(`/api/sheets/${encodeURIComponent(sheet)}/claims/bulk-void`, v),
    onSuccess: async () => {
      clearSelection(sheet);
      await qc.invalidateQueries({ queryKey: ['sheet', sheet] });
    },
  });

  return (
    <p>
      {reasons.length > 0 && (
        <>
          <select
            data-testid="bulk-void-reason"
            aria-label="Void reason for selected claims"
            value={reason}
            onChange={(e) => {
              setReason(e.target.value);
              run.reset();
            }}
          >
            <option value="">Void reason…</option>
            {reasons.map((r) => (
              <option key={r} value={r}>{r}</option>
            ))}
          </select>{' '}
        </>
      )}
      <button
        type="button"
        data-testid="bulk-void"
        disabled={run.isPending}
        onClick={() =>
          once(() => {
            run.reset();
            return run.mutateAsync({ ids: [...ids], reason: reasons.includes(reason) ? reason : '' });
          })
        }
      >
        Void selected claims ({ids.size})
      </button>
      {run.isSuccess && (
        <>
          {' '}Voided: <strong data-testid="bulk-voided">{run.data.voided}</strong>
          {' '}Refused: <strong data-testid="bulk-void-refused">{run.data.refused}</strong>
        </>
      )}
      {run.isError && (
        <span data-testid="bulk-void-error" role="alert">
          {' '}The selected claims could not be voided; try again.
        </span>
      )}
    </p>
  );
}

export const contribution = HomePage.fill({ order: 17.4, Component: BulkVoid });
