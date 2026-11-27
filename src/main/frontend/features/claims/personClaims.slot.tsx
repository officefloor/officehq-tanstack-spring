import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useSubmitOnce } from '../../query/submitOnce';
import { PersonColumnHeads, PersonColumns, PersonDetail } from '../../slots/defs/personColumns';
import { postJson, putJson } from '../../api/http';
import { useCurrentSheet, useCurrentUser } from '../session/session';
import type { Person } from '../people/people';
import { claimsKey, sumAmounts, useClaims } from './claims';
import type { Claim } from './claims';
import { claimDue, useRates } from '../rates/rates';
import { periodOf, usePeriods } from '../periods/periods';

// A person's claims: their claimed total as a column on the row, and under the row the list of
// their claims (newest first) with one form that adds a claim or, once a claim's editor is
// opened, saves that claim.

function ClaimedHead() {
  return <th>Claimed</th>;
}

function Claimed({ person }: { person: Person }) {
  const claims = useClaims();
  const mine = (claims.data ?? []).filter((c) => c.personId === person.id);
  return <td data-testid="person-claimed">{sumAmounts(mine)}</td>;
}

type Form = { amount: string; date: string; note: string };
const EMPTY: Form = { amount: '', date: '', note: '' };

type StatusAction = 'open' | 'settle' | 'void';

// A claim's status buttons. Every button is offered; one the claim's status does not allow is
// refused by the server and shows the claim's error, which goes with the next action on the claim.
function ClaimStatusActions({ claim }: { claim: Claim }) {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const queryClient = useQueryClient();
  const act = useMutation({
    mutationFn: (action: StatusAction) =>
      postJson<Claim>(`/api/sheets/${encodeURIComponent(sheet)}/claims/${claim.id}/${action}`, { by: user }),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheet) });
    },
  });
  const run = useSubmitOnce(act);
  return (
    <>
      <button type="button" data-testid="claim-open" disabled={act.isPending} onClick={() => run('open')}>
        Open
      </button>
      <button type="button" data-testid="claim-settle" disabled={act.isPending} onClick={() => run('settle')}>
        Settle
      </button>
      <button type="button" data-testid="claim-void" disabled={act.isPending} onClick={() => run('void')}>
        Void
      </button>
      {act.isError && (
        <span data-testid="claim-error">
          A draft claim can be opened or voided, an open claim settled (by someone other than who opened it) or voided; a settled or void claim cannot change, nor can a claim dated in a closed period.
        </span>
      )}
    </>
  );
}

function PersonClaims({ person }: { person: Person }) {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const claims = useClaims();
  const rates = useRates();
  const periods = usePeriods();
  const queryClient = useQueryClient();
  const [form, setForm] = useState<Form>(EMPTY);
  const [editing, setEditing] = useState<number | null>(null);

  const save = useMutation({
    mutationFn: (v: { id: number | null } & Form) => {
      const base = `/api/sheets/${encodeURIComponent(sheet)}`;
      const body = { amount: v.amount.trim(), date: v.date.trim(), note: v.note.trim(), by: user };
      return v.id === null
        ? postJson<Claim>(`${base}/people/${person.id}/claims`, body)
        : putJson<Claim>(`${base}/claims/${v.id}`, body);
    },
    onSuccess: async () => {
      setForm(EMPTY);
      setEditing(null);
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheet) });
    },
  });
  const submitSave = useSubmitOnce(save);

  const mine = (claims.data ?? []).filter((c) => c.personId === person.id);

  const change = (patch: Partial<Form>) => {
    setForm((f) => ({ ...f, ...patch }));
    save.reset();
  };

  const submit = (e: FormEvent) => {
    e.preventDefault();
    submitSave({ id: editing, ...form });
  };

  const openEditor = (c: Claim) => {
    save.reset();
    setEditing(c.id);
    setForm({ amount: c.amount, date: c.date, note: c.note });
  };

  const cancel = () => {
    save.reset();
    setEditing(null);
    setForm(EMPTY);
  };

  return (
    <div data-testid="person-claims">
      <table data-testid="claims-list">
        <tbody>
          {mine.map((c) => (
            <tr key={c.id} data-testid={`claim-row-${c.id}`}>
              <td data-testid="claim-number">{c.number ?? ''}</td>
              <td data-testid="claim-amount">{c.amount}</td>
              <td data-testid="claim-date">{c.date}</td>
              <td data-testid="claim-note">{c.note}</td>
              <td data-testid="claim-due">{rates.isSuccess ? claimDue(c, person.grade, rates.data) : (c.settledDue ?? '')}</td>
              <td data-testid="claim-status">{c.status}</td>
              <td data-testid="claim-stated">{c.stated ? 'yes' : 'no'}</td>
              <td data-testid="claim-opened-by">{c.openedBy ?? ''}</td>
              <td data-testid="claim-period">{periodOf(periods.data ?? [], c.date)?.name ?? ''}</td>
              <td>
                <ClaimStatusActions claim={c} />
                <button type="button" data-testid="claim-edit" onClick={() => openEditor(c)}>
                  Edit
                </button>
                {editing === c.id && (
                  <button type="button" data-testid="claim-cancel" onClick={cancel}>
                    Cancel
                  </button>
                )}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
      <form onSubmit={submit} data-testid="claim-form">
        <input
          data-testid="claim-form-amount"
          placeholder="Amount"
          inputMode="decimal"
          value={form.amount}
          onChange={(e) => change({ amount: e.target.value })}
        />
        <input
          data-testid="claim-form-date"
          placeholder="yyyy-mm-dd (today)"
          value={form.date}
          onChange={(e) => change({ date: e.target.value })}
        />
        <input
          data-testid="claim-form-note"
          placeholder="Note"
          value={form.note}
          onChange={(e) => change({ note: e.target.value })}
        />
        <button type="submit" data-testid="claim-form-submit" disabled={save.isPending}>
          {editing === null ? 'Add claim' : 'Save claim'}
        </button>
        {save.isError && (
          <span data-testid="claim-form-error">
            Enter an amount of 0.00 or more (up to two decimals) and a date as yyyy-mm-dd outside any closed period (a claim dated in a closed period cannot be edited).
          </span>
        )}
      </form>
    </div>
  );
}

export const contributions = [
  PersonColumnHeads.fill({ order: 10, Component: ClaimedHead }),
  PersonColumns.fill({ order: 10, Component: Claimed }),
  PersonDetail.fill({ order: 10, Component: PersonClaims }),
];
