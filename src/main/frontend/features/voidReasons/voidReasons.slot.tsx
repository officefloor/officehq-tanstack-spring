import { useState } from 'react';
import type { FormEvent } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { HttpError } from '../../api/http';
import { useSingleMutation } from '../../query/useSingleMutation';
import { HomeMain } from '../../slots/defs/homeMain';
import { useCurrentUser, useSheetId } from '../session/session';
import { useSheet } from '../sheet/sheetQuery';
import { addVoidReason, useVoidReasons, voidReasonsKey } from './voidReasonsQuery';

// The sheet's void reasons: a text entry that adds one (trimmed; blank or repeated is refused), and
// the list of them. While the list is not empty, voiding a claim needs a reason chosen from it.
function VoidReasons() {
  const [user] = useCurrentUser();
  const [sheetId] = useSheetId();
  const sheet = useSheet(sheetId, user);
  const reasons = useVoidReasons(sheetId, user, sheet.isSuccess);
  const queryClient = useQueryClient();
  const [text, setText] = useState('');
  const [error, setError] = useState('');

  const save = useSingleMutation({
    mutationFn: (r: string) => addVoidReason(sheetId, r, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: voidReasonsKey(sheetId) });
      setText('');
    },
    onError: (e) =>
      setError(
        e instanceof HttpError && e.status === 409
          ? 'That reason is already on the list.'
          : e instanceof HttpError && (e.status === 400 || e.status === 422)
            ? 'A void reason needs some text.'
            : 'The void reason could not be added.',
      ),
  });

  if (!user || !sheet.data) return null;

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    const r = text.trim();
    if (r === '') {
      setError('A void reason needs some text.');
      return;
    }
    if ((reasons.data ?? []).some((v) => v.reason === r)) {
      setError('That reason is already on the list.');
      return;
    }
    save.mutate(r);
  };

  return (
    <section data-testid="void-reasons">
      <h2>Void reasons</h2>
      <form onSubmit={submit}>
        <label>
          Reason{' '}
          <input
            data-testid="void-reason-text"
            value={text}
            onChange={(e) => {
              setText(e.target.value);
              setError('');
            }}
          />
        </label>{' '}
        <button type="submit" data-testid="void-reason-add" disabled={save.isPending}>
          Add reason
        </button>
        {error && (
          <span data-testid="void-reason-error" role="alert">
            {error}
          </span>
        )}
      </form>
      {reasons.isError && <p role="alert">The void reasons could not be loaded.</p>}
      <ul>
        {(reasons.data ?? []).map((v) => (
          <li key={v.id} data-testid={`void-reason-row-${v.reason}`}>
            <span data-testid="void-reason-shown">{v.reason}</span>
          </li>
        ))}
      </ul>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 7.6, Component: VoidReasons });
