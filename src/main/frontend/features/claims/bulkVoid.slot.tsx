import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { HomeMain } from '../../slots/defs/homeMain';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../query/submitOnce';
import { useCurrentSheet, useCurrentUser } from '../session/session';
import { useVoidReasons } from '../voidReasons/voidReasons';
import { useSelectedClaims } from './selection';

type Result = { voided: number; refused: number };

// Void the selected claims together, each in list order (the order of people, newest claim first
// within a person) by exactly the rules of voiding one claim, with the reason chosen here (offered
// when the sheet has void reasons); one that cannot be voided is left as it is. Shows how many were
// voided and how many refused; the counts are gone while the next press runs.
function BulkVoid() {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const queryClient = useQueryClient();
  const selected = useSelectedClaims();
  const voidReasons = useVoidReasons();
  const [reason, setReason] = useState('');
  const voidAll = useMutation({
    mutationFn: (v: { ids: number[]; reason: string }) =>
      postJson<Result>(`/api/sheets/${encodeURIComponent(sheet)}/claims/bulk-void`, { ...v, by: user }),
    onSuccess: async () => {
      selected.clear();
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheet] });
    },
  });
  const submit = useSubmitOnce(voidAll);
  if (!user || !sheet) return null;
  const reasons = voidReasons.data ?? [];
  return (
    <section data-testid="bulk-void-section">
      {reasons.length > 0 && (
        <select
          data-testid="bulk-void-reason"
          value={reason}
          onChange={(e) => {
            setReason(e.target.value);
            voidAll.reset();
          }}
        >
          <option value="">Void reason</option>
          {reasons.map((r) => (
            <option key={r.id} value={r.reason}>
              {r.reason}
            </option>
          ))}
        </select>
      )}
      <button
        type="button"
        data-testid="bulk-void"
        disabled={voidAll.isPending}
        onClick={() => submit({ ids: [...selected.ids], reason: reasons.some((r) => r.reason === reason) ? reason : '' })}
      >
        Void selected ({selected.ids.size})
      </button>
      {voidAll.isSuccess && (
        <span>
          {' '}Voided <strong data-testid="bulk-voided">{voidAll.data.voided}</strong>, refused{' '}
          <strong data-testid="bulk-void-refused">{voidAll.data.refused}</strong>
        </span>
      )}
      {voidAll.isError && <span data-testid="bulk-void-error"> The selected claims could not be voided.</span>}
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 18.5, Component: BulkVoid });
