import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson, putJson } from '../../api/http';
import { PersonCells, PersonHead } from '../../slots/defs/personRow';
import type { PersonView } from '../people/usePeople';
import { claimed, claimsKey, useClaims, type ClaimView } from './useClaims';
import { due, rateFor, useRates } from '../rates/useRates';

type Fields = { amount: string; date: string; note: string };
const EMPTY: Fields = { amount: '', date: '', note: '' };
const AMOUNT = /^\d+(\.\d{1,2})?$/;

function ClaimsHead() {
  return (
    <>
      <th>Claimed</th>
      <th>Claims</th>
    </>
  );
}

// A person's claims: their claimed total, a form that adds a claim (or saves the one whose editor
// is open), and their claims, newest first.
function PersonClaims({ sheetId, user, person }: { sheetId: string; user: string; person: PersonView }) {
  const all = useClaims(sheetId);
  const mine = (all.data ?? []).filter((c) => c.personId === person.id);
  const rates = useRates(sheetId);
  const pct = rateFor(rates.data, person.grade);
  const [fields, setFields] = useState<Fields>(EMPTY);
  const [editing, setEditing] = useState<number | undefined>(undefined);
  const queryClient = useQueryClient();
  const sheet = `/api/sheets/${encodeURIComponent(sheetId)}`;

  const save = useMutation({
    mutationFn: ({ id, f }: { id: number | undefined; f: Fields }) => {
      // A blank date takes the sheet's today, decided by the server.
      const body = { amount: f.amount.trim(), date: f.date.trim() || null, note: f.note, user };
      if (!AMOUNT.test(body.amount)) return Promise.reject(new Error('invalid amount'));
      return id === undefined
        ? postJson<ClaimView>(`${sheet}/people/${person.id}/claims`, body)
        : putJson<ClaimView>(`${sheet}/claims/${id}`, body);
    },
    onSuccess: async () => {
      setFields(EMPTY);
      setEditing(undefined);
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
    },
  });

  const change = (f: Partial<Fields>) => {
    setFields((prev) => ({ ...prev, ...f }));
    save.reset();
  };

  const openEditor = (c: ClaimView) => {
    save.reset();
    setFields({ amount: c.amount, date: c.date, note: c.note });
    setEditing(c.id);
  };

  const cancel = () => {
    save.reset();
    setFields(EMPTY);
    setEditing(undefined);
  };

  return (
    <>
      <td data-testid="person-claimed">{claimed(mine)}</td>
      <td>
        <form
          data-testid="claim-form"
          onSubmit={(e) => {
            e.preventDefault();
            save.reset();
            save.mutate({ id: editing, f: fields });
          }}
        >
          <input
            data-testid="claim-form-amount"
            aria-label="Amount"
            placeholder="Amount"
            inputMode="decimal"
            value={fields.amount}
            onChange={(e) => change({ amount: e.target.value })}
          />{' '}
          <input
            type="date"
            data-testid="claim-form-date"
            aria-label="Date"
            value={fields.date}
            onChange={(e) => change({ date: e.target.value })}
          />{' '}
          <input
            data-testid="claim-form-note"
            aria-label="Note"
            placeholder="Note"
            value={fields.note}
            onChange={(e) => change({ note: e.target.value })}
          />{' '}
          <button type="submit" data-testid="claim-form-submit" disabled={save.isPending}>
            {editing === undefined ? 'Add claim' : 'Save claim'}
          </button>
          {save.isError && (
            <p role="alert" data-testid="claim-form-error">
              A claim needs an amount of 0.00 or more, with at most two decimals.
            </p>
          )}
        </form>
        <ul data-testid="claim-list">
          {mine.map((c) => (
            <li key={c.id} data-testid={`claim-row-${c.id}`}>
              <span data-testid="claim-amount">{c.amount}</span>{' '}
              <span data-testid="claim-date">{c.date}</span>{' '}
              <span data-testid="claim-note">{c.note}</span>{' '}
              <span data-testid="claim-due">{due(c.amount, pct)}</span>{' '}
              {editing === c.id ? (
                <button type="button" data-testid="claim-cancel" onClick={cancel}>
                  Cancel
                </button>
              ) : (
                <button type="button" data-testid="claim-edit" onClick={() => openEditor(c)}>
                  Edit
                </button>
              )}
            </li>
          ))}
        </ul>
      </td>
    </>
  );
}

export const contributions = [
  PersonHead.fill({ order: 10, Component: ClaimsHead }),
  PersonCells.fill({ order: 10, Component: PersonClaims }),
];
