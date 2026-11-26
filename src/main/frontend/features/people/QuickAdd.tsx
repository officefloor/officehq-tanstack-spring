import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { HttpError, postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import type { Claim } from '../claims/useClaims';

/**
 * The quick-add bar: a name and an amount make a DRAFT claim dated the sheet's entry date (else its today), with an empty
 * note, for the person of that name (ignoring case and surrounding spaces) — adding them with the
 * sheet's default grade (A when none) first when the name is not on the sheet. It is one change on the server: when the person or the
 * claim is refused, nothing is stored and the bar shows its error.
 */
export function QuickAdd({ sheetId, user }: { sheetId: string; user: string }) {
  const [name, setName] = useState('');
  const [amount, setAmount] = useState('');
  const queryClient = useQueryClient();
  const [save, submit] = useSubmitOnce({
    mutationFn: (body: { name: string; amount: string; user: string }) =>
      postJson<Claim>(`/api/sheets/${encodeURIComponent(sheetId)}/quick-add`, body),
    onSuccess: async () => {
      // A person may have been added as well as the claim: re-read everything on the sheet.
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
      setName('');
      setAmount('');
    },
  });
  const field = (set: (v: string) => void) => (e: React.ChangeEvent<HTMLInputElement>) => {
    set(e.target.value);
    save.reset();
  };

  return (
    <form
      data-testid="quick-add"
      onSubmit={(e) => {
        e.preventDefault();
        submit({ name, amount: amount.trim(), user });
      }}
    >
      <h3>Quick add a claim</h3>
      <input data-testid="quick-name" placeholder="Name" value={name} onChange={field(setName)} />{' '}
      <input data-testid="quick-amount" placeholder="Amount" inputMode="decimal" value={amount} onChange={field(setAmount)} />{' '}
      <button type="submit" data-testid="quick-submit" disabled={save.isPending}>
        Add draft claim
      </button>
      {save.isError && (
        <p role="alert" data-testid="quick-error">
          {save.error instanceof HttpError && save.error.status === 409
            ? 'That claim could not be added: its date is in a closed period, or the name was just taken.'
            : 'A quick add needs a name and an amount of 0.00 or more, with at most two decimals.'}
        </p>
      )}
    </form>
  );
}
