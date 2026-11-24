import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { HomeMain } from '../../slots/defs/homeMain';
import { useSubmitOnce } from '../../api/once';
import { useCurrentUser } from '../session/session';
import { addVoidReason, useVoidReasons, voidReasonsKey } from './voidreasons';

// The sheet's void reasons: a text entry and an add button, and the list. A blank reason or one
// already on the list is refused, with the error beside the entry.
function VoidReasons({ sheetId }: { sheetId: string }) {
  const [user] = useCurrentUser();
  const queryClient = useQueryClient();
  const reasons = useVoidReasons(sheetId).data ?? [];
  const [text, setText] = useState('');
  const submitOnce = useSubmitOnce();

  const save = useMutation({
    mutationFn: (r: string) => addVoidReason(sheetId, r, user),
    onSuccess: async () => {
      setText('');
      await queryClient.invalidateQueries({ queryKey: voidReasonsKey(sheetId) });
    },
  });

  return (
    <section data-testid="void-reasons">
      <h2>Void reasons</h2>
      <form
        data-testid="void-reason-form"
        onSubmit={(e) => {
          e.preventDefault();
          submitOnce(() => {
            save.reset();
            return save.mutateAsync(text);
          });
        }}
      >
        <label>
          Reason{' '}
          <input
            data-testid="void-reason-text"
            type="text"
            value={text}
            onChange={(e) => {
              setText(e.target.value);
              save.reset();
            }}
          />
        </label>{' '}
        <button type="submit" data-testid="void-reason-add" disabled={save.isPending}>
          Add reason
        </button>
        {save.isError && (
          <span data-testid="void-reason-error" role="alert">
            A void reason must not be blank or already on the list.
          </span>
        )}
      </form>
      <ul data-testid="void-reason-list">
        {reasons.map((r) => (
          <li key={r.id} data-testid={`void-reason-row-${r.reason}`}>
            <span data-testid="void-reason-row-text">{r.reason}</span>
          </li>
        ))}
      </ul>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 9, Component: VoidReasons });
