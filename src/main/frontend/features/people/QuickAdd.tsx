import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { HttpError, postJson } from '../../api/http';
import { useSingleFlightMutation } from '../../api/useSingleFlightMutation';
import { claimsKey } from '../claims/useClaims';
import { peopleKey } from './usePeople';

type Fields = { name: string; amount: string };
const EMPTY: Fields = { name: '', amount: '' };
const AMOUNT = /^\d+(\.\d{1,2})?$/;

// The quick-add bar: a name and an amount make a DRAFT claim dated the sheet's entry date
// (else its today), with an
// empty note, for the person of that name (matched ignoring case and surrounding spaces). A name
// not on the sheet adds that person first, with the sheet's default grade (A when none). The server does it as one change: a
// refused claim leaves no new person behind.
export function QuickAdd({ sheetId, user }: { sheetId: string; user: string }) {
  const [fields, setFields] = useState<Fields>(EMPTY);
  const queryClient = useQueryClient();

  const add = useSingleFlightMutation({
    mutationFn: (f: Fields) => {
      const body = { name: f.name, amount: f.amount.trim(), user };
      if (!body.name.trim()) return Promise.reject(new Error('missing name'));
      if (!AMOUNT.test(body.amount)) return Promise.reject(new Error('invalid amount'));
      return postJson<{ claimId: number; personId: number }>(
        `/api/sheets/${encodeURIComponent(sheetId)}/quick-add`,
        body,
      );
    },
    onSuccess: async () => {
      setFields(EMPTY);
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) }),
        queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
      ]);
    },
  });

  const change = (f: Partial<Fields>) => {
    setFields((prev) => ({ ...prev, ...f }));
    add.reset();
  };

  return (
    <form
      data-testid="quick-add"
      onSubmit={(e) => {
        e.preventDefault();
        add.reset();
        add.mutate(fields);
      }}
    >
      <input
        data-testid="quick-name"
        aria-label="Name"
        placeholder="Name"
        value={fields.name}
        onChange={(e) => change({ name: e.target.value })}
      />{' '}
      <input
        data-testid="quick-amount"
        aria-label="Amount"
        placeholder="Amount"
        inputMode="decimal"
        value={fields.amount}
        onChange={(e) => change({ amount: e.target.value })}
      />{' '}
      <button type="submit" data-testid="quick-submit" disabled={add.isPending}>
        Quick add
      </button>
      {add.isError && (
        <p role="alert" data-testid="quick-error">
          {add.error instanceof HttpError && add.error.status === 409
            ? 'That claim falls in a closed period.'
            : 'Quick add needs a name and an amount of 0.00 or more with up to two decimals.'}
        </p>
      )}
    </form>
  );
}
