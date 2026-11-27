import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useSubmitOnce } from '../../query/submitOnce';
import { HomeMain } from '../../slots/defs/homeMain';
import { postJson } from '../../api/http';
import { useCurrentSheet, useCurrentUser } from '../session/session';
import { useVoidReasons, voidReasonsKey } from './voidReasons';
import type { VoidReasonRow } from './voidReasons';

// Void reasons: the sheet's list of reasons a claim may be voided with. A blank reason, or one
// already on the list (after trimming), is refused.

function VoidReasons() {
  const [sheet] = useCurrentSheet();
  // a fresh form (nothing typed, no old error) for each sheet loaded
  return <VoidReasonsPanel key={sheet} />;
}

function VoidReasonsPanel() {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const queryClient = useQueryClient();
  const [text, setText] = useState('');
  const reasons = useVoidReasons();

  const add = useMutation({
    mutationFn: (r: string) =>
      postJson<VoidReasonRow>(`/api/sheets/${encodeURIComponent(sheet)}/void-reasons`, { reason: r.trim(), by: user }),
    onSuccess: async () => {
      setText('');
      await queryClient.invalidateQueries({ queryKey: voidReasonsKey(sheet) });
    },
  });
  const submitAdd = useSubmitOnce(add);

  if (!user || !sheet) return null;

  const submit = (e: FormEvent) => {
    e.preventDefault();
    add.reset();
    submitAdd(text);
  };

  return (
    <section data-testid="void-reasons">
      <h2>Void reasons</h2>
      <form onSubmit={submit} data-testid="void-reason-form">
        <input
          data-testid="void-reason-text"
          placeholder="Reason"
          value={text}
          onChange={(e) => {
            setText(e.target.value);
            add.reset();
          }}
        />
        <button type="submit" data-testid="void-reason-add" disabled={add.isPending}>
          Add reason
        </button>
        {add.isError && (
          <span data-testid="void-reason-error">Enter a reason that is not blank and not already on the list.</span>
        )}
      </form>
      <ul data-testid="void-reason-rows">
        {(reasons.data ?? []).map((r) => (
          <li key={r.id} data-testid={`void-reason-row-${r.reason}`}>
            {r.reason}
          </li>
        ))}
      </ul>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 7.7, Component: VoidReasons });
