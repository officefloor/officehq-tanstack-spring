import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { SheetBody } from '../../slots/defs/sheetBody';
import type { VoidReasonEntry } from './useVoidReasons';
import { useVoidReasons, voidReasonsKey } from './useVoidReasons';

/**
 * The sheet's void reasons (one row each, in the order added) and the entry that adds one. While
 * the list is not empty, a claim is voided only with a reason chosen from it. A reason already on
 * the list (409), a blank one (400) or a user who may not edit is refused with the error beside the
 * entry, which goes as soon as the entry is changed or submitted again.
 */
function VoidReasons({ sheetId, user }: { sheetId: string; user: string }) {
  const list = useVoidReasons(sheetId);
  const [reason, setReason] = useState('');
  const queryClient = useQueryClient();
  const [save, submit] = useSubmitOnce({
    mutationFn: (body: { reason: string; user: string }) =>
      postJson<VoidReasonEntry>(`/api/sheets/${encodeURIComponent(sheetId)}/void-reasons`, body),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: voidReasonsKey(sheetId) });
      setReason('');
    },
  });

  return (
    <section>
      <h2>Void reasons</h2>
      <ul>
        {(list.data ?? []).map((r) => (
          <li key={r.id} data-testid={`void-reason-row-${r.reason}`}>
            {r.reason}
          </li>
        ))}
      </ul>
      <form
        onSubmit={(e) => {
          e.preventDefault();
          submit({ reason: reason.trim(), user });
        }}
      >
        <input
          data-testid="void-reason-text"
          aria-label="Void reason"
          placeholder="reason"
          value={reason}
          onChange={(e) => {
            setReason(e.target.value);
            save.reset();
          }}
        />{' '}
        <button type="submit" data-testid="void-reason-add" disabled={save.isPending}>
          Add void reason
        </button>
        {save.isError && (
          <span role="alert" data-testid="void-reason-error">
            {' '}
            The void reason could not be added: it must not be blank or already on the list.
          </span>
        )}
      </form>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 9, Component: VoidReasons });
