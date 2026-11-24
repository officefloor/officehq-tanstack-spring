import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useCurrentUser } from '../session/session';
import { addClaim, claimsKey, updateClaim } from './claims';
import type { Claim, ClaimInput } from './claims';
import { dueCents, showDue } from '../rates/rates';

const EMPTY: ClaimInput = { amount: '', date: '', note: '' };

// A person's claims, shown in their row: one form adds a claim, or, with a claim's editor open,
// saves its changes. The claims are listed newest first, each with its due at the person's grade's
// rate (n/a when that grade has no rate).
export function PersonClaims({ sheetId, personId, claims, rate }: { sheetId: string; personId: number; claims: Claim[]; rate: string | undefined }) {
  const [user] = useCurrentUser();
  const queryClient = useQueryClient();
  const [editingId, setEditingId] = useState<number | undefined>(undefined);
  const [form, setForm] = useState<ClaimInput>(EMPTY);

  const save = useMutation({
    mutationFn: (c: ClaimInput) =>
      editingId !== undefined ? updateClaim(sheetId, editingId, c, user) : addClaim(sheetId, personId, c, user),
    onSuccess: async () => {
      setForm(EMPTY);
      setEditingId(undefined);
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
    },
  });

  const change = (patch: Partial<ClaimInput>) => {
    setForm((f) => ({ ...f, ...patch }));
    save.reset();
  };

  const openEditor = (c: Claim) => {
    save.reset();
    setForm({ amount: c.amount, date: c.date, note: c.note });
    setEditingId(c.id);
  };

  const cancel = () => {
    save.reset();
    setForm(EMPTY);
    setEditingId(undefined);
  };

  return (
    <div data-testid="person-claims">
      <form
        data-testid="claim-form"
        onSubmit={(e) => {
          e.preventDefault();
          save.reset();
          // The server refuses a missing or negative amount, or one with more than two decimals.
          save.mutate(form);
        }}
      >
        <input
          data-testid="claim-form-amount"
          placeholder="Amount"
          inputMode="decimal"
          value={form.amount}
          onChange={(e) => change({ amount: e.target.value })}
        />{' '}
        <input data-testid="claim-form-date" type="date" value={form.date} onChange={(e) => change({ date: e.target.value })} />{' '}
        <input data-testid="claim-form-note" placeholder="Note" value={form.note} onChange={(e) => change({ note: e.target.value })} />{' '}
        <button type="submit" data-testid="claim-form-submit" disabled={save.isPending}>
          {editingId !== undefined ? 'Save claim' : 'Add claim'}
        </button>
        {save.isError && (
          <span data-testid="claim-form-error" role="alert">
            A claim needs an amount of 0.00 or more with up to two decimals.
          </span>
        )}
      </form>
      <ul data-testid="claim-list">
        {claims.map((c) => (
          <li key={c.id} data-testid={`claim-row-${c.id}`}>
            <span data-testid="claim-amount">{c.amount}</span>{' '}
            <span data-testid="claim-date">{c.date}</span>{' '}
            <span data-testid="claim-note" style={{ whiteSpace: 'pre' }}>{c.note}</span>{' '}
            <span data-testid="claim-due">{showDue(dueCents(c.amount, rate))}</span>{' '}
            <button type="button" data-testid="claim-edit" onClick={() => openEditor(c)}>
              Edit
            </button>
            {editingId === c.id && (
              <button type="button" data-testid="claim-cancel" onClick={cancel}>
                Cancel
              </button>
            )}
          </li>
        ))}
      </ul>
    </div>
  );
}
