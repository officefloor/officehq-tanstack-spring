import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson, putJson } from '../../api/http';
import { PeopleHead, PersonCells } from '../../slots/defs/personRow';
import { AMOUNT, claimsKey, useClaims, type Claim } from './claims';
import { usePeople } from '../people/people';
import { NA, dueOn, format, hundredths, rateByGrade, useRates } from '../rates/rates';

type Fields = { amount: string; date: string; note: string };
const EMPTY: Fields = { amount: '', date: '', note: '' };

function ClaimsHead() {
  return <th>Claims</th>;
}

// A person's claims, newest first, and the one form that adds a claim or — with a claim's editor
// open — saves that claim. Opening the editor fills the form with the claim's values; a blank
// date takes the sheet's today.
function PersonClaims({ sheet, personId }: { sheet: string; personId: number }) {
  const qc = useQueryClient();
  const claims = useClaims(sheet);
  const mine = (claims.data ?? []).filter((c) => c.personId === personId);
  // Which claim is being edited, and the form's fields: set in the same click that opens the
  // editor, so the form is filled before anything is typed into it.
  const [editingId, setEditingId] = useState<number | undefined>(undefined);
  const [fields, setFields] = useState<Fields>(EMPTY);
  const editing = mine.find((c) => c.id === editingId);
  // A claim's due: its amount times its person's grade's rate; n/a when the grade has no rate.
  const people = usePeople(sheet);
  const rates = useRates(sheet);
  const grade = people.data?.find((p) => p.id === personId)?.grade;
  const rate = grade === undefined ? undefined : rateByGrade(rates.data).get(grade);

  const base = `/api/sheets/${encodeURIComponent(sheet)}`;
  const save = useMutation({
    mutationFn: (body: Fields) => {
      if (!AMOUNT.test(body.amount.trim())) return Promise.reject(new Error('amount'));
      return editing
        ? putJson<Claim>(`${base}/claims/${editing.id}`, body)
        : postJson<Claim>(`${base}/people/${personId}/claims`, body);
    },
    onSuccess: async () => {
      setFields(EMPTY);
      setEditingId(undefined);
      await qc.invalidateQueries({ queryKey: claimsKey(sheet) });
    },
  });

  const set = (key: keyof Fields) => (e: React.ChangeEvent<HTMLInputElement>) => {
    setFields((f) => ({ ...f, [key]: e.target.value }));
    save.reset();
  };
  const open = (c: Claim) => {
    save.reset();
    setEditingId(c.id);
    setFields({ amount: c.amount, date: c.date, note: c.note });
  };
  const close = () => {
    save.reset();
    setEditingId(undefined);
    setFields(EMPTY);
  };

  return (
    <td>
      <ul data-testid="claims">
        {mine.map((c) => (
          <li key={c.id} data-testid={`claim-row-${c.id}`}>
            <span data-testid="claim-amount">{c.amount}</span>{' '}
            <span data-testid="claim-date">{c.date}</span>{' '}
            <span data-testid="claim-note">{c.note}</span>{' '}
            <span data-testid="claim-due">{rate === undefined ? NA : format(dueOn(hundredths(c.amount), rate))}</span>{' '}
            <button type="button" data-testid="claim-edit" onClick={() => open(c)}>
              Edit
            </button>
            {editing?.id === c.id && (
              <button type="button" data-testid="claim-cancel" onClick={close}>
                Cancel
              </button>
            )}
          </li>
        ))}
      </ul>
      <form
        data-testid="claim-form"
        onSubmit={(e) => {
          e.preventDefault();
          save.reset();
          save.mutate(fields);
        }}
      >
        <input data-testid="claim-form-amount" placeholder="Amount" value={fields.amount} onChange={set('amount')} />{' '}
        <input data-testid="claim-form-date" placeholder="YYYY-MM-DD" value={fields.date} onChange={set('date')} />{' '}
        <input data-testid="claim-form-note" placeholder="Note" value={fields.note} onChange={set('note')} />{' '}
        <button type="submit" data-testid="claim-form-submit" disabled={save.isPending}>
          {editing ? 'Save claim' : 'Add claim'}
        </button>
        {save.isError && (
          <span data-testid="claim-form-error" role="alert">
            Enter an amount of 0.00 or more with up to two decimals, and a real date as YYYY-MM-DD.
          </span>
        )}
      </form>
    </td>
  );
}

export const contributions = [
  PeopleHead.fill({ order: 20, Component: ClaimsHead }),
  PersonCells.fill({ order: 20, Component: PersonClaims }),
];
