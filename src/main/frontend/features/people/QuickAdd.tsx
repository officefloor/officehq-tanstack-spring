import { useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { HttpError, postJson } from '../../api/http';
import { useSubmitMutation } from '../../api/useSubmitMutation';
import { AMOUNT, type Claim } from '../claims/claims';
import { useCurrentUser } from '../session/session';

/** Quick-add a DRAFT claim of an amount, dated the sheet's today with an empty note, for the person
 *  named; a name not on the sheet adds that person first, with grade A. */
function useQuickAdd(sheet: string) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: (f: { name: string; amount: string }) =>
      postJson<Claim>(`/api/sheets/${encodeURIComponent(sheet)}/quick-claims`, { user, ...f }),
    onSuccess: () =>
      Promise.all([
        client.invalidateQueries({ queryKey: ['people', sheet] }),
        client.invalidateQueries({ queryKey: ['claims', sheet] }),
      ]),
  });
}

/** The quick-add bar on the people list: a name and an amount. */
export function QuickAdd({ sheet }: { sheet: string }) {
  const add = useQuickAdd(sheet);
  const [name, setName] = useState('');
  const [amount, setAmount] = useState('');
  const [invalid, setInvalid] = useState(false);
  const changed = () => {
    setInvalid(false);
    add.reset();
  };
  return (
    <form
      data-testid="quick-add"
      onSubmit={(e) => {
        e.preventDefault();
        changed();
        const f = { name, amount: amount.trim() };
        if (name.trim() === '' || !AMOUNT.test(f.amount)) {
          setInvalid(true);
          return;
        }
        add.mutate(f, {
          onSuccess: () => {
            setName('');
            setAmount('');
          },
        });
      }}
    >
      Quick add{' '}
      <input
        data-testid="quick-name"
        placeholder="Name"
        value={name}
        onChange={(e) => {
          setName(e.target.value);
          changed();
        }}
      />{' '}
      <input
        data-testid="quick-amount"
        placeholder="Amount"
        size={8}
        value={amount}
        onChange={(e) => {
          setAmount(e.target.value);
          changed();
        }}
      />{' '}
      <button type="submit" data-testid="quick-submit" disabled={add.isPending}>
        Add draft claim
      </button>
      {(invalid || add.isError) && (
        <p data-testid="quick-error">
          {invalid
            ? 'A name is required, and an amount of 0.00 or more with up to two decimals.'
            : add.error instanceof HttpError && add.error.status === 423
              ? "A claim dated inside a closed period cannot be added; the sheet's today is in one."
              : add.error instanceof HttpError && add.error.status === 422
                ? "The person is retired; a claim cannot be dated after their retirement date."
                : 'Could not add the claim.'}
        </p>
      )}
    </form>
  );
}
