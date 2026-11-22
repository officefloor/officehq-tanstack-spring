import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson, putJson } from '../../api/http';
import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import type { Person } from '../people/people';
import { AMOUNT, claimsRootKey, personClaimsPath, useClaims, useClaimSummary } from './claims';
import type { Claim } from './claims';
import { dueKey, useDues } from '../due/due';

const ISO_DATE = /^\d{4}-\d{2}-\d{2}$/;

function validDate(s: string): boolean {
  if (!ISO_DATE.test(s)) return false;
  const [y, m, d] = s.split('-').map(Number);
  const dt = new Date(Date.UTC(y, m - 1, d));
  return dt.getUTCFullYear() === y && dt.getUTCMonth() === m - 1 && dt.getUTCDate() === d;
}

/** A person's claimed. */
function ClaimedCell({ sheet, person }: { user: string; sheet: string; person: Person }) {
  const summary = useClaimSummary(sheet);
  return <td data-testid="person-claimed">{summary.data ? (summary.data.claimed[person.id] ?? '0.00') : ''}</td>;
}

/** A person's claims, newest first, and the form that adds (or edits) one. */
function ClaimsCell({ user, sheet, person }: { user: string; sheet: string; person: Person }) {
  const claims = useClaims(sheet);
  const dues = useDues(sheet);
  const queryClient = useQueryClient();
  const [editing, setEditing] = useState<number | undefined>(undefined);
  const [amount, setAmount] = useState('');
  const [date, setDate] = useState('');
  const [note, setNote] = useState('');
  const [error, setError] = useState('');

  const mine = (claims.data ?? []).filter((c) => c.personId === person.id);

  const reset = () => {
    setEditing(undefined);
    setAmount('');
    setDate('');
    setNote('');
    setError('');
  };

  const save = useMutation({
    mutationFn: (body: { id?: number; amount: string; date: string | null; note: string }) => {
      const payload = { user, amount: body.amount, date: body.date, note: body.note };
      return body.id === undefined
        ? postJson<Claim>(personClaimsPath(sheet, person.id), payload)
        : putJson<Claim>(`${personClaimsPath(sheet, person.id)}/${body.id}`, payload);
    },
    onSuccess: async () => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: claimsRootKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: dueKey(sheet) }),
      ]);
      reset();
    },
    onError: () => setError('That claim could not be saved.'),
  });

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    const a = amount.trim();
    const d = date.trim();
    if (!AMOUNT.test(a)) {
      setError('Type an amount of 0.00 or more, with up to two decimals.');
      return;
    }
    if (d !== '' && !validDate(d)) {
      setError('Type a date as YYYY-MM-DD, or leave it blank for today.');
      return;
    }
    save.mutate({ id: editing, amount: a, date: d === '' ? null : d, note });
  };

  const openEditor = (c: Claim) => {
    setError('');
    setEditing(c.id);
    setAmount(c.amount);
    setDate(c.date);
    setNote(c.note);
  };

  const field = (set: (v: string) => void) => (e: { target: { value: string } }) => {
    set(e.target.value);
    setError('');
  };

  return (
    <td>
      <ul data-testid="claim-list">
        {mine.map((c) => (
          <li key={c.id} data-testid={`claim-row-${c.id}`}>
            <span data-testid="claim-amount">{c.amount}</span>{' '}
            <span data-testid="claim-date">{c.date}</span>{' '}
            <span data-testid="claim-note" style={{ whiteSpace: 'pre' }}>
              {c.note}
            </span>{' '}
            <span data-testid="claim-due">{dues.data?.claims[c.id] ?? ''}</span>{' '}
            <button type="button" data-testid="claim-edit" onClick={() => openEditor(c)}>
              Edit
            </button>
            {editing === c.id && (
              <>
                {' '}
                <button type="button" data-testid="claim-cancel" onClick={reset}>
                  Cancel
                </button>
              </>
            )}
          </li>
        ))}
      </ul>
      <form onSubmit={submit} data-testid="claim-form">
        <input data-testid="claim-form-amount" placeholder="Amount" value={amount} onChange={field(setAmount)} />{' '}
        <input data-testid="claim-form-date" placeholder="YYYY-MM-DD" value={date} onChange={field(setDate)} />{' '}
        <input data-testid="claim-form-note" placeholder="Note" value={note} onChange={field(setNote)} />{' '}
        <button type="submit" data-testid="claim-form-submit" disabled={save.isPending}>
          {editing === undefined ? 'Add claim' : 'Save claim'}
        </button>
        {error && (
          <p role="alert" data-testid="claim-form-error">
            {error}
          </p>
        )}
      </form>
    </td>
  );
}

export const contributions = [
  PersonColumns.fill({ order: 10, Component: () => <th>Claimed</th> }),
  PersonColumns.fill({ order: 20, Component: () => <th>Claims</th> }),
  PersonCells.fill({ order: 10, Component: ClaimedCell }),
  PersonCells.fill({ order: 20, Component: ClaimsCell }),
];
