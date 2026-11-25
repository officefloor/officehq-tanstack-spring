import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson, putJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { claimsKey } from './useClaims';
import type { Claim } from './useClaims';

/**
 * A person's claim form: adds a claim to them, or — given `editing` — saves that claim's changes.
 * Opening a claim's editor fills the form with its values (the form is keyed by what it edits).
 * A blank date takes the sheet's today.
 */
export function ClaimForm({ sheetId, user, personId, editing, onDone }: {
  sheetId: string;
  user: string;
  personId: number;
  editing?: Claim;
  onDone: () => void;
}) {
  const [amount, setAmount] = useState(editing?.amount ?? '');
  const [date, setDate] = useState(editing?.date ?? '');
  const [note, setNote] = useState(editing?.note ?? '');
  const queryClient = useQueryClient();
  const sheet = `/api/sheets/${encodeURIComponent(sheetId)}`;
  const [save, submit] = useSubmitOnce({
    mutationFn: (body: { amount: string; date: string | null; note: string; user: string }) =>
      editing
        ? putJson<Claim>(`${sheet}/claims/${editing.id}`, body)
        : postJson<Claim>(`${sheet}/people/${personId}/claims`, body),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
      if (editing) {
        onDone();
      } else {
        setAmount('');
        setDate('');
        setNote('');
      }
    },
  });
  const field = (set: (v: string) => void) => (e: React.ChangeEvent<HTMLInputElement>) => {
    set(e.target.value);
    save.reset();
  };

  return (
    <form
      data-testid="claim-form"
      onSubmit={(e) => {
        e.preventDefault();
        // An amount that is missing, below 0.00 or with more than two decimals is refused (400) by
        // the server, which shows the form's error.
        submit({ amount: amount.trim(), date: date.trim() || null, note, user });
      }}
    >
      <input data-testid="claim-form-amount" placeholder="Amount" inputMode="decimal" value={amount} onChange={field(setAmount)} />{' '}
      <input type="date" data-testid="claim-form-date" value={date} onChange={field(setDate)} />{' '}
      <input data-testid="claim-form-note" placeholder="Note" value={note} onChange={field(setNote)} />{' '}
      <button type="submit" data-testid="claim-form-submit" disabled={save.isPending}>
        {editing ? 'Save claim' : 'Add claim'}
      </button>
      {save.isError && (
        <p role="alert" data-testid="claim-form-error">
          A claim needs an amount of 0.00 or more, with at most two decimals, and a valid date
          outside any closed period and not after the person's retirement date.{editing && ' Only a DRAFT claim can be edited.'}
        </p>
      )}
    </form>
  );
}
