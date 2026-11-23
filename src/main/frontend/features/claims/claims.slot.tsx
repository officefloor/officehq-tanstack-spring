import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson, putJson } from '../../api/http';
import { ClaimRow } from '../../slots/defs/claimRow';
import { PeopleHead, PersonRow } from '../../slots/defs/personRow';
import { SheetMain } from '../../slots/defs/sheetMain';
import { usePeople } from '../people/people';
import type { Person } from '../people/people';
import { CLAIM_AMOUNT, CLAIM_NUMBER, claimsKey, countsFor, sumAmounts, useClaims } from './claims';
import type { Claim, ClaimStatus } from './claims';
import { useSubmitOnce } from '../../query/useSubmitOnce';

type Fields = { amount: string; date: string; note: string; corrects: string };
const EMPTY: Fields = { amount: '', date: '', note: '', corrects: '' };

/** The status buttons, each the status it moves the claim to. */
const ACTIONS: { action: string; label: string; status: ClaimStatus }[] = [
  { action: 'open', label: 'Open', status: 'OPEN' },
  { action: 'settle', label: 'Settle', status: 'SETTLED' },
  { action: 'void', label: 'Void', status: 'VOID' },
];

/** A claim's status and the buttons that change it; a change the server refuses shows an error. */
function ClaimStatusControls({ sheetId, user, claim }: { sheetId: string; user: string; claim: Claim }) {
  const [error, setError] = useState('');
  const queryClient = useQueryClient();
  const once = useSubmitOnce();
  const move = useMutation({
    mutationFn: (status: ClaimStatus) =>
      postJson<Claim>(`/api/sheets/${encodeURIComponent(sheetId)}/claims/${claim.id}/status`, { user, status }),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
    },
    onError: (_e, status) =>
      setError(
        status === 'SETTLED' && claim.openedBy === user
          ? 'You opened this claim, so someone else must settle it.'
          : status === 'SETTLED'
            ? 'This claim cannot be settled: its status or period does not allow it, or its due is above the clerk limit.'
            : 'That status change is not allowed.',
      ),
  });
  return (
    <>
      <span data-testid="claim-status">{claim.status}</span>{' '}
      {ACTIONS.map((a) => (
        <button
          key={a.action}
          type="button"
          data-testid={`claim-${a.action}`}
          disabled={move.isPending}
          onClick={() => {
            setError('');
            once(() => move.mutateAsync(a.status));
          }}
        >
          {a.label}
        </button>
      ))}
      {error && (
        <span role="alert" data-testid="claim-error">
          {error}
        </span>
      )}
    </>
  );
}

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
      const corrects = f.corrects.trim();
      const body = { user, amount: f.amount.trim(), date: f.date || null, note: f.note,
        corrects: corrects === '' ? null : Number(corrects) };
      return editingId === undefined
        ? postJson<Claim>(`${base}/people/${person.id}/claims`, body)
        : putJson<Claim>(`${base}/claims/${editingId}`, body);
    },
    onSuccess: async () => {
      setFields(EMPTY);
      setEditingId(undefined);
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
    },
    onError: (_e, f) =>
      setError(
        editingId !== undefined && mine.find((c) => c.id === editingId)?.status !== 'DRAFT'
          ? 'Only a draft claim can be edited. To change an open claim, void it and add a new one.'
          : f.amount.trim().startsWith('-')
            ? 'A negative amount is a correction: name the number of a settled claim of this person it corrects.'
            : 'That claim could not be saved.',
      ),
  });

  const change = (f: Partial<Fields>) => {
    setFields((prev) => ({ ...prev, ...f }));
    setError('');
  };

  const once = useSubmitOnce();
  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    if (!CLAIM_AMOUNT.test(fields.amount.trim())) {
      setError('Enter an amount with up to two decimals.');
      return;
    }
    if (!CLAIM_NUMBER.test(fields.corrects.trim())) {
      setError('Enter the number of the claim this corrects, or leave it blank.');
      return;
    }
    once(() => save.mutateAsync(fields));
  };

  const openEditor = (c: Claim) => {
    setError('');
    setFields({ amount: c.amount, date: c.date, note: c.note, corrects: c.corrects === null ? '' : String(c.corrects) });
    setEditingId(c.id);
  };

  const cancel = () => {
    setError('');
    setFields(EMPTY);
    setEditingId(undefined);
  };

  return (
    <>
      <td data-testid="person-claimed">{sumAmounts(mine.filter((c) => countsFor(c, person)).map((c) => c.amount))}</td>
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
          <input
            aria-label="Corrects claim number"
            placeholder="Corrects #"
            inputMode="numeric"
            data-testid="claim-form-corrects"
            value={fields.corrects}
            onChange={(e) => change({ corrects: e.target.value })}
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
              <span data-testid="claim-number">{c.number ?? ''}</span>{' '}
              <span data-testid="claim-amount">{c.amount}</span>{' '}
              <span data-testid="claim-date">{c.date}</span>{' '}
              <span data-testid="claim-note">{c.note}</span>{' '}
              <span data-testid="claim-corrects">{c.corrects ?? ''}</span>{' '}
              <span data-testid="claim-opened-by">{c.openedBy ?? ''}</span>{' '}
              <ClaimRow.Slot sheetId={sheetId} user={user} person={person} claim={c} />{' '}
              <ClaimStatusControls sheetId={sheetId} user={user} claim={c} />{' '}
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

/** The sheet's claimed-total: everyone's OPEN and SETTLED claims added up (a held person's OPEN
 *  claims left out). */
function ClaimedTotal({ sheetId }: { sheetId: string; user: string }) {
  const claims = useClaims(sheetId);
  const people = usePeople(sheetId);
  const byId = new Map((people.data ?? []).map((p) => [p.id, p]));
  return (
    <section data-testid="claims-rollup">
      <p>
        Claimed total:{' '}
        <strong data-testid="rollup-claimed-total">{sumAmounts(
            (claims.data ?? []).filter((c) => countsFor(c, byId.get(c.personId))).map((c) => c.amount),
          )}</strong>
      </p>
    </section>
  );
}

export const contributions = [
  PeopleHead.fill({ order: 20, Component: ClaimsHead }),
  PersonRow.fill({ order: 20, Component: PersonClaims }),
  SheetMain.fill({ order: 20, Component: ClaimedTotal }),
];
