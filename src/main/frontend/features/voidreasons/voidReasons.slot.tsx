import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/submitOnce';
import { SheetPanels } from '../../slots/defs/sheetPanels';
import { useVoidReasons, voidReasonsKey, voidReasonsPath } from './voidReasons';

/**
 * The sheet's void reasons and a form to add one. While the list is not empty, voiding a claim
 * needs a reason chosen from it.
 */
function VoidReasons({ user, sheet }: { user: string; sheet: string }) {
  const reasons = useVoidReasons(sheet);
  const queryClient = useQueryClient();
  const [text, setText] = useState('');
  const [error, setError] = useState('');

  const once = useSubmitOnce();
  const add = useMutation({
    onSettled: once.release,
    mutationFn: (reason: string) => postJson<string[]>(voidReasonsPath(sheet), { user, reason }),
    onSuccess: (saved) => {
      queryClient.setQueryData(voidReasonsKey(sheet), saved);
      setText('');
    },
    onError: () => setError('That reason could not be added; it may already be on the list.'),
  });

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    const r = text.trim();
    if (r === '') {
      setError('Type a reason.');
      return;
    }
    if ((reasons.data ?? []).includes(r)) {
      setError(`${r} is already a void reason.`);
      return;
    }
    if (!once.take()) return;
    add.mutate(r);
  };

  return (
    <section data-testid="void-reasons-panel">
      <h2>Void reasons</h2>
      <ul>
        {(reasons.data ?? []).map((r) => (
          <li key={r} data-testid={`void-reason-row-${r}`}>
            {r}
          </li>
        ))}
      </ul>
      <form onSubmit={submit}>
        <input
          data-testid="void-reason-text"
          placeholder="Reason"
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
          <p role="alert" data-testid="void-reason-error">
            {error}
          </p>
        )}
      </form>
    </section>
  );
}

export const contribution = SheetPanels.fill({ order: 6.5, Component: VoidReasons });
