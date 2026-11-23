import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { HttpError, postJson, putJson } from '../../api/http';
import { ClaimRow } from '../../slots/defs/claimRow';
import { PeopleHead, PersonRow } from '../../slots/defs/personRow';
import { SheetMain } from '../../slots/defs/sheetMain';
import { usePeople } from '../people/people';
import type { Person } from '../people/people';
import { AMOUNT, CLAIM_AMOUNT, CLAIM_NUMBER, claimsKey, countsFor, sumAmounts, useClaims } from './claims';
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

/** What a claim's controls do: move it to a status, or a steward's approve or reject. */
type Move = { kind: 'status'; status: ClaimStatus } | { kind: 'approve' } | { kind: 'reject'; reason: string }
  | { kind: 'reassign'; personId: number } | { kind: 'resettle' } | { kind: 'defer'; until: string }
  | { kind: 'proof' } | { kind: 'split'; amount: string } | { kind: 'redate'; date: string };

/** Why a move the server refused was refused, as the row shows it. */
function refusal(move: Move, claim: Claim, user: string, forbidden = false): string {
  if (forbidden && move.kind === 'status') {
    const verb = move.status === 'OPEN' ? 'open' : move.status === 'SETTLED' ? 'settle' : 'void';
    return `Your role may not ${verb} a claim.`;
  }
  if (forbidden && move.kind === 'reassign') return 'Your role may not reassign a claim.';
  if (forbidden && move.kind === 'split') return 'Your role may not split a claim: it may not open the new one.';
  if (move.kind === 'redate') {
    return 'This claim cannot be re-dated: only a steward can re-date an OPEN or PENDING claim, not in a closed period nor into one, and not after the person\'s retirement.';
  }
  if (move.kind === 'split') {
    return 'This claim cannot be split: only an OPEN claim, not deferred and not in a closed period, can be split, by an amount more than 0.00 and less than its own.';
  }
  if (move.kind === 'proof') {
    return 'This claim cannot be given a proof: a SETTLED or VOID claim, or one in a closed period, cannot.';
  }
  const needsProof = claim.proofs === 0
    ? ' A claim whose due is above the proof threshold needs a proof first.' : '';
  if (move.kind === 'approve') {
    return claim.openedBy === user
      ? 'You opened this claim, so someone else must approve it.'
      : `This claim cannot be approved: only a steward can approve a PENDING claim.${needsProof}`;
  }
  if (move.kind === 'reassign') {
    return 'This claim cannot be reassigned: only a role allowed to reassign can move a DRAFT, OPEN or PENDING claim to another person.';
  }
  if (move.kind === 'resettle') {
    return 'This claim cannot be re-settled: only a steward can re-settle a SETTLED claim in an open period.';
  }
  if (move.kind === 'defer') {
    return 'This claim cannot be deferred: only an OPEN claim in an open period can be deferred, to a date after today.';
  }
  if (move.kind === 'reject') return 'This claim cannot be rejected: only a steward can reject a PENDING claim.';
  if (move.status === 'SETTLED' && claim.openedBy === user) return 'You opened this claim, so someone else must settle it.';
  if (move.status === 'SETTLED' && claim.deferred) return 'This claim is deferred: it cannot be settled until its date.';
  if (move.status === 'SETTLED') return `This claim cannot be settled: its status or period does not allow it.${needsProof}`;
  if (move.status === 'VOID' && claim.status === 'SETTLED') {
    return 'This claim cannot be voided: only a steward can void a SETTLED claim, within 7 days of its settlement and in an open period.';
  }
  return 'That status change is not allowed.';
}

/** A claim's status and the buttons that change it; a change the server refuses shows an error. */
function ClaimStatusControls({ sheetId, user, claim }: { sheetId: string; user: string; claim: Claim }) {
  const [error, setError] = useState('');
  const [reason, setReason] = useState('');
  const [to, setTo] = useState('');
  const [deferUntil, setDeferUntil] = useState('');
  const [splitAmount, setSplitAmount] = useState('');
  const [redateTo, setRedateTo] = useState('');
  const people = usePeople(sheetId);
  const queryClient = useQueryClient();
  const once = useSubmitOnce();
  const base = `/api/sheets/${encodeURIComponent(sheetId)}/claims/${claim.id}`;
  const move = useMutation({
    mutationFn: (m: Move) =>
      m.kind === 'status'
        ? postJson<Claim>(`${base}/status`, { user, status: m.status })
        : m.kind === 'approve'
          ? postJson<Claim>(`${base}/approve`, { user })
          : m.kind === 'proof'
          ? postJson<Claim>(`${base}/proofs`, { user })
          : m.kind === 'resettle'
          ? postJson<Claim>(`${base}/resettle`, { user })
          : m.kind === 'defer'
          ? postJson<Claim>(`${base}/defer`, { user, until: m.until })
          : m.kind === 'redate'
          ? postJson<Claim>(`${base}/redate`, { user, date: m.date })
          : m.kind === 'split'
          ? postJson<Claim>(`${base}/split`, { user, amount: m.amount })
          : m.kind === 'reassign'
            ? postJson<Claim>(`${base}/reassign`, { user, personId: m.personId })
            : postJson<Claim>(`${base}/reject`, { user, reason: m.reason }),
    onSuccess: async (_c, m) => {
      if (m.kind === 'reject') setReason('');
      if (m.kind === 'defer') setDeferUntil('');
      if (m.kind === 'split') setSplitAmount('');
      if (m.kind === 'redate') setRedateTo('');
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
    },
    onError: (e, m) => setError(refusal(m, claim, user, e instanceof HttpError && e.status === 403)),
  });
  const run = (m: Move) => {
    setError('');
    once(() => move.mutateAsync(m));
  };
  return (
    <>
      <span data-testid="claim-status">{claim.status}</span>{' '}
      {ACTIONS.map((a) => (
        <button
          key={a.action}
          type="button"
          data-testid={`claim-${a.action}`}
          disabled={move.isPending}
          onClick={() => run({ kind: 'status', status: a.status })}
        >
          {a.label}
        </button>
      ))}{' '}
      <button type="button" data-testid="claim-approve" disabled={move.isPending} onClick={() => run({ kind: 'approve' })}>
        Approve
      </button>{' '}
      <input
        aria-label="Reject reason"
        placeholder="Reason"
        data-testid="claim-reject-reason"
        value={reason}
        onChange={(e) => {
          setReason(e.target.value);
          setError('');
        }}
      />{' '}
      <button
        type="button"
        data-testid="claim-reject"
        disabled={move.isPending}
        onClick={() => {
          if (reason.trim() === '') {
            setError('Enter the reason for rejecting this claim.');
            return;
          }
          run({ kind: 'reject', reason: reason.trim() });
        }}
      >
        Reject
      </button>{' '}
      <select
        aria-label="Reassign to"
        data-testid="claim-reassign-to"
        value={to}
        onChange={(e) => {
          setTo(e.target.value);
          setError('');
        }}
      >
        <option value="">Move to…</option>
        {(people.data ?? []).map((p) => (
          <option key={p.id} value={String(p.id)}>
            {p.name}
          </option>
        ))}
      </select>{' '}
      <button
        type="button"
        data-testid="claim-reassign"
        disabled={move.isPending}
        onClick={() => {
          if (to === '') {
            setError('Choose the person to move this claim to.');
            return;
          }
          run({ kind: 'reassign', personId: Number(to) });
        }}
      >
        Reassign
      </button>{' '}
      <button type="button" data-testid="claim-resettle" disabled={move.isPending} onClick={() => run({ kind: 'resettle' })}>
        Re-settle
      </button>{' '}
      proofs <span data-testid="claim-proofs">{claim.proofs}</span>{' '}
      <button type="button" data-testid="claim-proof" disabled={move.isPending} onClick={() => run({ kind: 'proof' })}>
        Add proof
      </button>{' '}
      deferred <span data-testid="claim-deferred">{claim.deferred ? 'yes' : 'no'}</span>{' '}
      until <span data-testid="claim-deferred-until">{claim.deferredUntil ?? ''}</span>{' '}
      <input
        type="date"
        aria-label="Defer until"
        data-testid="claim-defer-date"
        value={deferUntil}
        onChange={(e) => {
          setDeferUntil(e.target.value);
          setError('');
        }}
      />{' '}
      <button
        type="button"
        data-testid="claim-defer"
        disabled={move.isPending}
        onClick={() => {
          if (!/^\d{4}-\d{2}-\d{2}$/.test(deferUntil)) {
            setError('Enter the date to defer this claim until.');
            return;
          }
          run({ kind: 'defer', until: deferUntil });
        }}
      >
        Defer
      </button>{' '}
      <input
        type="date"
        aria-label="Re-date to"
        data-testid="claim-date-new"
        value={redateTo}
        onChange={(e) => {
          setRedateTo(e.target.value);
          setError('');
        }}
      />{' '}
      <button
        type="button"
        data-testid="claim-redate"
        disabled={move.isPending}
        onClick={() => {
          if (!/^\d{4}-\d{2}-\d{2}$/.test(redateTo)) {
            setError('Enter the new date for this claim.');
            return;
          }
          run({ kind: 'redate', date: redateTo });
        }}
      >
        Re-date
      </button>{' '}
      split from <span data-testid="claim-split-from">{claim.splitFrom ?? ''}</span>{' '}
      <input
        aria-label="Split amount"
        placeholder="Split amount"
        inputMode="decimal"
        data-testid="claim-split-amount"
        value={splitAmount}
        onChange={(e) => {
          setSplitAmount(e.target.value);
          setError('');
        }}
      />{' '}
      <button
        type="button"
        data-testid="claim-split"
        disabled={move.isPending}
        onClick={() => {
          if (!AMOUNT.test(splitAmount.trim())) {
            setError('Enter the amount to split off, with up to two decimals.');
            return;
          }
          run({ kind: 'split', amount: splitAmount.trim() });
        }}
      >
        Split
      </button>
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
        corrects: corrects === '' ? null : corrects };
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
          ? 'Only a draft claim can be edited. To change an open or pending claim, void it and add a new one.'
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
              <ol data-testid="claim-log">
                {c.log.map((l, i) => (
                  <li key={i} data-testid="claim-log-line">
                    {`${l.status} by ${l.by} on ${l.on} due=${l.due ?? 'n/a'}`}
                  </li>
                ))}
              </ol>
            </li>
          ))}
        </ul>
      </td>
    </>
  );
}

/** The sheet's claimed-total: everyone's OPEN, PENDING and SETTLED claims added up (a held
 *  person's open claims left out). */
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
