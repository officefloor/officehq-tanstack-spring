import { useState, type FormEvent } from 'react';
import { PersonHead, PersonRow } from '../../slots/defs/personRow';
import { usePeople } from '../people/usePeople';
import { dueOf, money, useRateOf } from '../rates/useRates';
import { claimed, useClaims, useSaveClaim, type Claim } from './useClaims';

function ClaimedHead() {
  return <th>Claimed</th>;
}

/** The person's claimed: the sum of their claims' amounts. */
function PersonClaimed({ sheetId, personId }: { sheetId: string; personId: number }) {
  const claims = useClaims(sheetId);
  const mine = (claims.data ?? []).filter((c) => c.personId === personId);
  return <td data-testid="person-claimed">{claimed(mine)}</td>;
}

function ClaimsHead() {
  return <th>Claims</th>;
}

/**
 * The person's claims, newest first, and the one form that adds a claim or, once a claim's edit
 * button is pressed, edits that claim.
 */
function PersonClaims({ sheetId, personId }: { sheetId: string; personId: number }) {
  const claims = useClaims(sheetId);
  const mine = (claims.data ?? []).filter((c) => c.personId === personId);
  const save = useSaveClaim(sheetId, personId);
  // each claim's due: its amount at the rate for its person's grade; n/a when that has no rate
  const grade = (usePeople(sheetId).data ?? []).find((p) => p.id === personId)?.grade;
  const rate = useRateOf(sheetId)(grade ?? '');
  const [editId, setEditId] = useState<number | null>(null);
  const [amount, setAmount] = useState('');
  const [date, setDate] = useState('');
  const [note, setNote] = useState('');

  const resetForm = () => {
    setEditId(null);
    setAmount('');
    setDate('');
    setNote('');
  };

  const openEditor = (c: Claim) => {
    save.reset();
    setEditId(c.id);
    setAmount(c.amount);
    setDate(c.date);
    setNote(c.note);
  };

  const submit = (e: FormEvent) => {
    e.preventDefault();
    save.reset();
    // an amount that is not a number with up to two decimals, 0.00 or more, or a date that is
    // not a date, is refused (400): the form keeps its values and shows its error
    save.mutate({ id: editId, input: { amount, date, note } }, { onSuccess: resetForm });
  };

  const field = (set: (v: string) => void) => (e: { target: { value: string } }) => {
    set(e.target.value);
    save.reset();
  };

  return (
    <td data-testid="person-claims">
      <ul data-testid="claim-list">
        {mine.map((c) => (
          <li key={c.id} data-testid={`claim-row-${c.id}`}>
            <span data-testid="claim-amount">{c.amount}</span>{' '}
            <span data-testid="claim-date">{c.date}</span>{' '}
            <span data-testid="claim-note">{c.note}</span>{' '}
            <span data-testid="claim-due">{rate === null ? 'n/a' : money(dueOf(c.amount, rate))}</span>{' '}
            {editId === c.id ? (
              <button
                type="button"
                data-testid="claim-cancel"
                onClick={() => {
                  save.reset();
                  resetForm();
                }}
              >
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
      <form data-testid="claim-form" onSubmit={submit}>
        <input data-testid="claim-form-amount" placeholder="0.00" value={amount} onChange={field(setAmount)} />{' '}
        <input data-testid="claim-form-date" placeholder="yyyy-mm-dd" value={date} onChange={field(setDate)} />{' '}
        <input data-testid="claim-form-note" placeholder="note" value={note} onChange={field(setNote)} />{' '}
        <button type="submit" data-testid="claim-form-submit" disabled={save.isPending}>
          {editId === null ? 'Add claim' : 'Save claim'}
        </button>
        {save.isError && (
          <p role="alert" data-testid="claim-form-error">
            Enter an amount of 0.00 or more with up to two decimals, and a date as yyyy-mm-dd.
          </p>
        )}
      </form>
    </td>
  );
}

export const contributions = [
  PersonHead.fill({ order: 10, Component: ClaimedHead }),
  PersonRow.fill({ order: 10, Component: PersonClaimed }),
  PersonHead.fill({ order: 20, Component: ClaimsHead }),
  PersonRow.fill({ order: 20, Component: PersonClaims }),
];
