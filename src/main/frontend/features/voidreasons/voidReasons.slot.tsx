import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { SheetMain } from '../../slots/defs/sheetMain';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { voidReasonsKey, useVoidReasons } from './voidReasons';
import type { VoidReason } from './voidReasons';

/** The sheet's list of void reasons and the entry that adds one; a blank reason or one already on
 *  the list is refused. While the list is not empty, voiding a claim needs a reason from it. */
function VoidReasons({ sheetId, user }: { sheetId: string; user: string }) {
  const reasons = useVoidReasons(sheetId).data ?? [];
  const [text, setText] = useState('');
  const [error, setError] = useState('');
  const queryClient = useQueryClient();
  const once = useSubmitOnce();

  const add = useMutation({
    mutationFn: (reason: string) =>
      postJson<VoidReason>(`/api/sheets/${encodeURIComponent(sheetId)}/void-reasons`, { user, reason }),
    onSuccess: async () => {
      setText('');
      await queryClient.invalidateQueries({ queryKey: voidReasonsKey(sheetId) });
    },
    onError: () => setError('That void reason could not be added: it is blank or already on the list.'),
  });

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    const reason = text.trim();
    if (reason === '') {
      setError('Enter a void reason.');
      return;
    }
    if (reasons.some((r) => r.reason === reason)) {
      setError('That void reason is already on the list.');
      return;
    }
    once(() => add.mutateAsync(reason));
  };

  return (
    <section data-testid="void-reasons-panel">
      <h2>Void reasons</h2>
      <ul>
        {reasons.map((r) => (
          <li key={r.reason} data-testid={`void-reason-row-${r.reason}`}>
            <span data-testid="void-reason-row-text">{r.reason}</span>
          </li>
        ))}
      </ul>
      <form onSubmit={submit}>
        <input
          aria-label="Void reason"
          placeholder="Void reason"
          data-testid="void-reason-text"
          value={text}
          onChange={(e) => {
            setText(e.target.value);
            setError('');
          }}
        />{' '}
        <button type="submit" data-testid="void-reason-add" disabled={add.isPending}>
          Add reason
        </button>
        {error && (
          <span role="alert" data-testid="void-reason-error">
            {error}
          </span>
        )}
      </form>
    </section>
  );
}

export const contribution = SheetMain.fill({ order: 8, Component: VoidReasons });
