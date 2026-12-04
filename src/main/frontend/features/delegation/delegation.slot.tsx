import { useState } from 'react';
import type { FormEvent } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { HttpError } from '../../api/http';
import { useSingleMutation } from '../../query/useSingleMutation';
import { HomeMain } from '../../slots/defs/homeMain';
import { useCurrentUser, useSheetId } from '../session/session';
import { useSheet } from '../sheet/sheetQuery';
import { delegate, delegationsKey, useDelegations } from './delegationQuery';

const DATE = /^\d{4}-\d{2}-\d{2}$/;

// Delegation of the steward role: a steward hands the role to a user from a from-date to a to-date
// (inclusive; blank: the sheet's today). While the sheet's today is inside the range that user acts
// as a steward in every rule, on behalf of the steward who delegated.
function DelegationPanel() {
  const [user] = useCurrentUser();
  const [sheetId] = useSheetId();
  const sheet = useSheet(sheetId, user);
  const delegations = useDelegations(sheetId, user, sheet.isSuccess);

  if (!user || !sheet.data) return null;

  return (
    <section data-testid="delegation">
      <h2>Delegation</h2>
      <DelegateForm sheetId={sheetId} user={user} />
      {delegations.isError && <p role="alert">The delegations could not be loaded.</p>}
      <ul>
        {(delegations.data ?? []).map((d) => (
          <li key={d.id} data-testid="delegate-line">
            <span data-testid="delegate-line-user">{d.user}</span> acts as steward for{' '}
            <span data-testid="delegate-line-by">{d.by}</span> from{' '}
            <span data-testid="delegate-line-from">{d.from}</span> to{' '}
            <span data-testid="delegate-line-to">{d.to}</span>
          </li>
        ))}
      </ul>
    </section>
  );
}

function DelegateForm({ sheetId, user }: { sheetId: string; user: string }) {
  const queryClient = useQueryClient();
  const [name, setName] = useState('');
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [error, setError] = useState('');

  const save = useSingleMutation({
    mutationFn: (v: { user: string; from: string; to: string }) => delegate(sheetId, v, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: delegationsKey(sheetId) });
      setName('');
      setFrom('');
      setTo('');
    },
    onError: (e) =>
      setError(
        e instanceof HttpError && e.status === 403
          ? 'Only a steward can delegate the steward role.'
          : 'The delegation could not be made: the to-date is before the from-date.',
      ),
  });

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    const n = name.trim();
    const f = from.trim();
    const t = to.trim();
    if (n === '') {
      setError('The steward role is delegated to a user name.');
      return;
    }
    if ((f !== '' && !DATE.test(f)) || (t !== '' && !DATE.test(t))) {
      setError('A date is yyyy-MM-dd.');
      return;
    }
    if (f !== '' && t !== '' && t < f) {
      setError('The to-date is before the from-date.');
      return;
    }
    save.mutate({ user: n, from: f, to: t });
  };

  const change = (set: (v: string) => void) => (e: { target: { value: string } }) => {
    set(e.target.value);
    setError('');
  };

  return (
    <form onSubmit={submit} data-testid="delegate-form">
      <label>
        User <input data-testid="delegate-user" value={name} onChange={change(setName)} />
      </label>{' '}
      <label>
        From <input data-testid="delegate-from" placeholder="yyyy-MM-dd" value={from} onChange={change(setFrom)} />
      </label>{' '}
      <label>
        To <input data-testid="delegate-to" placeholder="yyyy-MM-dd" value={to} onChange={change(setTo)} />
      </label>{' '}
      <button type="submit" data-testid="delegate-submit" disabled={save.isPending}>
        Delegate
      </button>
      {error && (
        <span data-testid="delegate-error" role="alert">
          {error}
        </span>
      )}
    </form>
  );
}

export const contribution = HomeMain.fill({ order: 8, Component: DelegationPanel });
