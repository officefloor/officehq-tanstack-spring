import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson, putJson } from '../../api/http';
import { ClaimRow } from '../../slots/defs/claimRow';
import { PeopleHead, PersonRow } from '../../slots/defs/personRow';
import { SheetMain } from '../../slots/defs/sheetMain';
import type { Person } from '../people/people';
import { AMOUNT, claimsKey, sumAmounts, useClaims } from './claims';
import type { Claim } from './claims';

type Fields = { amount: string; date: string; note: string };
const EMPTY: Fields = { amount: '', date: '', note: '' };

function ClaimsHead() {
  return (
    <>
      <th>Claimed</th>
      <th>Claims</th>
    </>
  );
}

/** A person's claimed total, their claims (newest first), and the form that adds or edits one. */
function PersonClaims({ sheetId, user, person }: { sheetId: string; user: string; person: Person }) {
  const claims = useClaims(sheetId);
  const mine = (claims.data ?? []).filter((c) => c.personId === person.id);
  const [editingId, setEditingId] = useState<number | undefined>(undefined);
  const [fields, setFields] = useState<Fields>(EMPTY);
  const [error, setError] = useState('');
  const queryClient = useQueryClient();

  const base = `/api/sheets/${encodeURIComponent(sheetId)}`;
  const save = useMutation({
    mutationFn: (f: Fields) => {
      const body = { user, amount: f.amount.trim(), date: f.date || null, note: f.note };
      return editingId === undefined
        ? postJson<Claim>(`${base}/people/${person.id}/claims`, body)
        : putJson<Claim>(`${base}/claims/${editingId}`, body);
    },
    onSuccess: async () => {
      setFields(EMPTY);
      setEditingId(undefined);
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
    },
    onError: () => setError('That claim could not be saved.'),
  });

  const change = (f: Partial<Fields>) => {
    setFields((prev) => ({ ...prev, ...f }));
    setError('');
  };

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    if (!AMOUNT.test(fields.amount.trim())) {
      setError('Enter an amount of 0.00 or more, with up to two decimals.');
      return;
    }
    save.mutate(fields);
  };

  const openEditor = (c: Claim) => {
    setError('');
    setFields({ amount: c.amount, date: c.date, note: c.note });
    setEditingId(c.id);
  };

  const cancel = () => {
    setError('');
    setFields(EMPTY);
    setEditingId(undefined);
  };

  return (
    <>
      <td data-testid="person-claimed">{sumAmounts(mine.map((c) => c.amount))}</td>
      <td>
        <form data-testid="claim-form" onSubmit={submit}>
          <input
            aria-label="Amount"
            placeholder="Amount"
            inputMode="decimal"
            data-testid="claim-form-amount"
            value={fields.amount}
            onChange={(e) => change({ amount: e.target.value })}
          />{' '}
          <input
            type="date"
            aria-label="Date"
            data-testid="claim-form-date"
            value={fields.date}
            onChange={(e) => change({ date: e.target.value })}
          />{' '}
          <input
            aria-label="Note"
            placeholder="Note"
            data-testid="claim-form-note"
            value={fields.note}
            onChange={(e) => change({ note: e.target.value })}
          />{' '}
          <button type="submit" data-testid="claim-form-submit" disabled={save.isPending}>
            {editingId === undefined ? 'Add claim' : 'Save claim'}
          </button>
          {error && (
            <p role="alert" data-testid="claim-form-error">
              {error}
            </p>
          )}
        </form>
        <ul data-testid="claim-list">
          {mine.map((c) => (
            <li key={c.id} data-testid={`claim-row-${c.id}`}>
              <span data-testid="claim-amount">{c.amount}</span>{' '}
              <span data-testid="claim-date">{c.date}</span>{' '}
              <span data-testid="claim-note">{c.note}</span>{' '}
              <ClaimRow.Slot sheetId={sheetId} user={user} person={person} claim={c} />{' '}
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
      </td>
    </>
  );
}

/** The sheet's claimed-total: everyone's claims added up. */
function ClaimedTotal({ sheetId }: { sheetId: string; user: string }) {
  const claims = useClaims(sheetId);
  return (
    <section data-testid="claims-rollup">
      <p>
        Claimed total:{' '}
        <strong data-testid="rollup-claimed-total">{sumAmounts((claims.data ?? []).map((c) => c.amount))}</strong>
      </p>
    </section>
  );
}

export const contributions = [
  PeopleHead.fill({ order: 20, Component: ClaimsHead }),
  PersonRow.fill({ order: 20, Component: PersonClaims }),
  SheetMain.fill({ order: 20, Component: ClaimedTotal }),
];
