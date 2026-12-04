import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { PersonColumnCells, PersonColumnHeads } from '../../slots/defs/personColumns';
import { asNumber, useSearchParam } from '../../url/useSearchParam';
import type { Person } from '../people/peopleQuery';
import { due, rateFor, useRates } from '../rates/ratesQuery';
import { AMOUNT, addClaim, claimsKey, updateClaim, useClaims } from './claimsQuery';
import type { Claim, ClaimInput } from './claimsQuery';

// The "Claims" column of the people table: a person's claims, newest first, and the form that
// adds one (or saves the claim being edited — URL search param `editClaim`).
function ClaimsCell({ person, sheetId, user }: { person: Person; sheetId: string; user: string }) {
  const claims = useClaims(sheetId, user);
  const rates = useRates(sheetId, user);
  const [editingId, setEditingId] = useSearchParam('editClaim', asNumber);
  const mine = (claims.data ?? []).filter((c) => c.personId === person.id);
  const editing = mine.find((c) => c.id === editingId);

  return (
    <td>
      <ClaimForm
        key={editing ? `edit-${editing.id}` : 'add'}
        sheetId={sheetId}
        user={user}
        person={person}
        editing={editing}
        onDone={() => setEditingId(undefined)}
      />
      <ul>
        {mine.map((c) => (
          <li key={c.id} data-testid={`claim-row-${c.id}`}>
            <span data-testid="claim-amount">{c.amount}</span>{' '}
            <span data-testid="claim-date">{c.date}</span>{' '}
            <span data-testid="claim-note">{c.note}</span>{' '}
            <span data-testid="claim-due">{rates.data ? due(c.amount, rateFor(rates.data, person.grade)) : ''}</span>{' '}
            {c.id === editing?.id ? (
              <button type="button" data-testid="claim-cancel" onClick={() => setEditingId(undefined)}>
                Cancel
              </button>
            ) : (
              <button type="button" data-testid="claim-edit" onClick={() => setEditingId(c.id)}>
                Edit
              </button>
            )}
          </li>
        ))}
      </ul>
    </td>
  );
}

function ClaimForm({
  sheetId,
  user,
  person,
  editing,
  onDone,
}: {
  sheetId: string;
  user: string;
  person: Person;
  editing?: Claim;
  onDone: () => void;
}) {
  const queryClient = useQueryClient();
  const [amount, setAmount] = useState(editing?.amount ?? '');
  const [date, setDate] = useState(editing?.date ?? '');
  const [note, setNote] = useState(editing?.note ?? '');
  const [error, setError] = useState('');

  const save = useMutation({
    mutationFn: (input: ClaimInput) =>
      editing ? updateClaim(sheetId, editing.id, input, user) : addClaim(sheetId, person.id, input, user),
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
    onError: () => setError('The claim could not be saved.'),
  });

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    const a = amount.trim();
    if (!AMOUNT.test(a)) {
      setError('An amount is 0.00 or more, with up to two decimals.');
      return;
    }
    save.mutate({ amount: a, date: date.trim() || null, note });
  };

  const edited = <T,>(set: (v: T) => void) => (v: T) => {
    set(v);
    setError('');
  };

  return (
    <form onSubmit={submit} data-testid="claim-form">
      <input
        data-testid="claim-form-amount"
        aria-label="Amount"
        placeholder="Amount"
        inputMode="decimal"
        value={amount}
        onChange={(e) => edited(setAmount)(e.target.value)}
      />{' '}
      <input
        type="date"
        data-testid="claim-form-date"
        aria-label="Date"
        value={date}
        onChange={(e) => edited(setDate)(e.target.value)}
      />{' '}
      <input
        data-testid="claim-form-note"
        aria-label="Note"
        placeholder="Note"
        value={note}
        onChange={(e) => edited(setNote)(e.target.value)}
      />{' '}
      <button type="submit" data-testid="claim-form-submit" disabled={save.isPending}>
        {editing ? 'Save claim' : 'Add claim'}
      </button>
      {error && (
        <span data-testid="claim-form-error" role="alert">
          {error}
        </span>
      )}
    </form>
  );
}

export const contributions = [
  PersonColumnHeads.fill({ order: 20, Component: () => <th>Claims</th> }),
  PersonColumnCells.fill({ order: 20, Component: ClaimsCell }),
];
