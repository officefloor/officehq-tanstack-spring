import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useSubmitOnce } from '../../api/submitOnce';
import { HttpError, postJson } from '../../api/http';
import { PeopleTools } from '../../slots/defs/personRow';
import { noteAddedHere, peopleKey } from '../people/people';
import type { Person } from '../people/people';
import { AMOUNT, claimsRootKey } from '../claims/claims';
import { dueKey } from '../due/due';

const quickAddPath = (sheet: string) => `/api/sheets/${encodeURIComponent(sheet)}/quick-add`;

/**
 * The quick-add bar: a name and an amount make a DRAFT claim dated the sheet's today, adding the
 * person (the sheet's default grade) first when the name is not on the sheet. The whole quick-add is one change.
 */
function QuickAdd({ user, sheet }: { user: string; sheet: string }) {
  const queryClient = useQueryClient();
  const [name, setName] = useState('');
  const [amount, setAmount] = useState('');
  const [error, setError] = useState('');

  const once = useSubmitOnce();
  const add = useMutation({
    onSettled: once.release,
    mutationFn: (body: { name: string; amount: string }) =>
      postJson<{ claimId: number; personId: number }>(quickAddPath(sheet), { user, ...body }),
    onSuccess: async (added) => {
      // Only a person the quick-add made is noted, never one already on the sheet.
      const known = queryClient.getQueryData<Person[]>(peopleKey(sheet));
      if (known && !known.some((p) => p.id === added.personId)) noteAddedHere(queryClient, sheet, added.personId);
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: peopleKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: claimsRootKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: dueKey(sheet) }),
      ]);
      setName('');
      setAmount('');
    },
    onError: (e) =>
      setError(
        e instanceof HttpError && e.status === 409
          ? 'That claim cannot be added now.'
          : 'That quick-add could not be saved.',
      ),
  });

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    const n = name.trim();
    const a = amount.trim();
    if (!n) {
      setError('A name is required.');
      return;
    }
    if (!AMOUNT.test(a)) {
      setError('Type an amount of 0.00 or more, with up to two decimals.');
      return;
    }
    if (!once.take()) return;
    add.mutate({ name: n, amount: a });
  };

  const field = (set: (v: string) => void) => (e: { target: { value: string } }) => {
    set(e.target.value);
    setError('');
  };

  return (
    <form onSubmit={submit} data-testid="quick-form">
      <input data-testid="quick-name" placeholder="Name" value={name} onChange={field(setName)} />{' '}
      <input data-testid="quick-amount" placeholder="Amount" value={amount} onChange={field(setAmount)} />{' '}
      <button type="submit" data-testid="quick-submit" disabled={add.isPending}>
        Quick add
      </button>
      {error && (
        <p role="alert" data-testid="quick-error">
          {error}
        </p>
      )}
    </form>
  );
}

export const contribution = PeopleTools.fill({ order: 10, Component: QuickAdd });
