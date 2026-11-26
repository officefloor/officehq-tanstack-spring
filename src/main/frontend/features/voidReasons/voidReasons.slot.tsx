import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSingleFlightMutation } from '../../api/useSingleFlightMutation';
import { SheetBody } from '../../slots/defs/sheetBody';
import { voidReasonsKey, useVoidReasons, type VoidReasonView } from './useVoidReasons';

// The sheet's void reasons and an entry that adds one. While the list is not empty, voiding a claim
// needs a reason chosen from it (the claim's select). A blank reason, or one already on the list, is
// refused, shown beside the entry.
function VoidReasons({ sheetId, user }: { sheetId: string; user: string }) {
  const reasons = useVoidReasons(sheetId);
  const [text, setText] = useState('');
  const queryClient = useQueryClient();

  const add = useSingleFlightMutation({
    mutationFn: (r: string) => {
      if (r === '') return Promise.reject(new Error('blank reason'));
      if ((reasons.data ?? []).some((v) => v.reason === r)) return Promise.reject(new Error('repeated reason'));
      return postJson<VoidReasonView>(`/api/sheets/${encodeURIComponent(sheetId)}/void-reasons`, { reason: r, user });
    },
    onSuccess: async () => {
      setText('');
      await queryClient.invalidateQueries({ queryKey: voidReasonsKey(sheetId) });
    },
  });

  return (
    <section data-testid="void-reasons-panel">
      <h2>Void reasons</h2>
      <ul data-testid="void-reason-list">
        {(reasons.data ?? []).map((r) => (
          <li key={r.id} data-testid={`void-reason-row-${r.reason}`}>
            {r.reason}
          </li>
        ))}
      </ul>
      <form
        onSubmit={(e) => {
          e.preventDefault();
          add.reset();
          add.mutate(text.trim());
        }}
      >
        <label>
          Reason{' '}
          <input
            data-testid="void-reason-text"
            value={text}
            onChange={(e) => {
              setText(e.target.value);
              add.reset();
            }}
          />
        </label>{' '}
        <button type="submit" data-testid="void-reason-add" disabled={add.isPending}>
          Add reason
        </button>
        {add.isError && (
          <span role="alert" data-testid="void-reason-error">
            {' '}A void reason needs a text not already on the list.
          </span>
        )}
      </form>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 7.6, Component: VoidReasons });
