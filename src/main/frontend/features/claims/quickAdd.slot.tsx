import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { HttpError, postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { HomePage } from '../../slots/defs/homePage';
import { peopleKey } from '../people/people';
import { AMOUNT, claimsKey, type Claim } from './claims';

type Fields = { name: string; amount: string };
const EMPTY: Fields = { name: '', amount: '' };

// The quick-add bar above the people list: a name and an amount make a DRAFT claim dated the sheet's
// today with an empty note; a name not on the sheet adds that person first, with the sheet's default grade (blank: A). The store
// does both in one change, so a refused claim leaves no new person behind.
function QuickAdd({ sheet }: { sheet: string }) {
  const qc = useQueryClient();
  const [fields, setFields] = useState<Fields>(EMPTY);
  const submitOnce = useSubmitOnce();
  const add = useMutation({
    mutationFn: (body: Fields) => {
      if (body.name.trim() === '') return Promise.reject(new Error('name'));
      if (!AMOUNT.test(body.amount.trim())) return Promise.reject(new Error('amount'));
      return postJson<Claim>(`/api/sheets/${encodeURIComponent(sheet)}/quick-add`, body);
    },
    onSuccess: async () => {
      setFields(EMPTY);
      await Promise.all([
        qc.invalidateQueries({ queryKey: peopleKey(sheet) }),
        qc.invalidateQueries({ queryKey: claimsKey(sheet) }),
      ]);
    },
  });

  const set = (key: keyof Fields) => (e: React.ChangeEvent<HTMLInputElement>) => {
    setFields((f) => ({ ...f, [key]: e.target.value }));
    add.reset();
  };

  return (
    <form
      data-testid="quick-add"
      onSubmit={(e) => {
        e.preventDefault();
        submitOnce(() => {
          add.reset();
          return add.mutateAsync(fields);
        });
      }}
    >
      <h2>Quick add a claim</h2>
      <input data-testid="quick-name" placeholder="Name" value={fields.name} onChange={set('name')} />{' '}
      <input data-testid="quick-amount" placeholder="Amount" value={fields.amount} onChange={set('amount')} />{' '}
      <button type="submit" data-testid="quick-submit" disabled={add.isPending}>
        Add claim
      </button>
      {add.isError && (
        <span data-testid="quick-error" role="alert">
          {' '}
          {add.error instanceof HttpError && add.error.status === 409
            ? 'That claim cannot be added: it would be due inside a closed period, or the name was just taken.'
            : 'Enter a name, and an amount of 0.00 or more with up to two decimals.'}
        </span>
      )}
    </form>
  );
}

export const contribution = HomePage.fill({ order: 15, Component: QuickAdd });
