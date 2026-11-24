import { useEffect, useRef, useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { HttpError, postJson, putJson } from '../../api/http';
import { ClaimRow } from '../../slots/defs/claimRow';
import { PeopleHead, PersonRow } from '../../slots/defs/personRow';
import { SheetMain } from '../../slots/defs/sheetMain';
import { usePeople } from '../people/people';
import type { Person } from '../people/people';
import { AMOUNT, CLAIM_AMOUNT, CLAIM_NUMBER, claimsKey, countsFor, countsForClaimed, sumAmounts, useClaims } from './claims';
import type { Claim, ClaimStatus } from './claims';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { periodOf, usePeriods } from '../periods/periods';
import type { Period } from '../periods/periods';
import { useVoidReasons } from '../voidreasons/voidReasons';
import { useTemplates } from '../templates/templates';
import { useShowsColumn } from '../columns/columns';
import { hundredths } from '../rates/rates';

type Fields = { amount: string; date: string; note: string; corrects: string; ref: string; tags: string };
const EMPTY: Fields = { amount: '', date: '', note: '', corrects: '', ref: '', tags: '' };

/** The status buttons, each the status it moves the claim to. */
const ACTIONS: { action: string; label: string; status: ClaimStatus }[] = [
  { action: 'open', label: 'Open', status: 'OPEN' },
  { action: 'settle', label: 'Settle', status: 'SETTLED' },
  { action: 'void', label: 'Void', status: 'VOID' },
];

/** What a claim's controls do: move it to a status, or a steward's approve or reject. */
type Move = { kind: 'status'; status: ClaimStatus; voidReason?: string; settleOn?: string } | { kind: 'approve' } | { kind: 'reject'; reason: string }
  | { kind: 'review' } | { kind: 'assignReview'; assignee: string }
  | { kind: 'reassign'; personId: number } | { kind: 'resettle' } | { kind: 'defer'; until: string } | { kind: 'waive' } | { kind: 'hold' }
  | { kind: 'proof'; proofKind: string } | { kind: 'remind' } | { kind: 'split'; amount: string } | { kind: 'settlePart'; amount: string } | { kind: 'redate'; date: string } | { kind: 'dueBy'; dueBy: string }
  | { kind: 'comment'; text: string } | { kind: 'delete' } | { kind: 'restore' }
  | { kind: 'line'; label: string; qty: string; unit: string }
  | { kind: 'share'; personId: number; share: string };

/** Why a move the server refused was refused, as the row shows it. */
function refusal(move: Move, claim: Claim, user: string, forbidden = false): string {
  if (forbidden && move.kind === 'status') {
    const verb = move.status === 'OPEN' ? 'open' : move.status === 'SETTLED' ? 'settle' : 'void';
    return `Your role may not ${verb} a claim.`;
  }
  if (forbidden && move.kind === 'reassign') return 'Your role may not reassign a claim.';
  if (forbidden && move.kind === 'settlePart') return 'Your role may not part-settle a claim: it may not split or settle it.';
  if (move.kind === 'settlePart') {
    return 'This claim cannot be part-settled: the split and the settle must both be allowed (an OPEN claim you did not open or last edit, with proof when its due needs it, by an amount more than 0.00 and less than its own).';
  }
  if (forbidden && move.kind === 'split') return 'Your role may not split a claim: it may not open the new one.';
  if (move.kind === 'delete') {
    return 'This claim cannot be deleted: only a DRAFT claim not in a closed period can be deleted.';
  }
  if (move.kind === 'restore') {
    return 'This claim cannot be restored: only a DELETED claim can be restored, on the day it was deleted and not in a closed period.';
  }
  if (move.kind === 'dueBy') {
    return 'This claim\'s due-by cannot be set: only a steward can set the due-by of a DRAFT, OPEN or PENDING claim, not in or into a closed period.';
  }
  if (move.kind === 'redate') {
    return 'This claim cannot be re-dated: only a steward can re-date an OPEN or PENDING claim not in a closed period, and not after the person\'s retirement.';
  }
  if (move.kind === 'split') {
    return 'This claim cannot be split: only an OPEN claim, not deferred and not in a closed period, can be split, by an amount more than 0.00 and less than its own.';
  }
  if (move.kind === 'line') {
    if (forbidden) return 'Your role may not edit a claim.';
    if (claim.lockedBy !== null && claim.lockedBy !== user) return LOCKED;
    return 'This line cannot be added: only a DRAFT claim not in a closed period can have lines, each with a label, a whole quantity of at least 1 and a unit amount of two decimals.';
  }
  if (move.kind === 'share') {
    return 'This claim cannot be shared with that person: not with its own person, nor with one already holding a share, nor so the shares total more than 100.00; a SETTLED, VOID or DELETED claim cannot be shared.';
  }
  if (move.kind === 'comment') {
    return forbidden ? 'Your role may not comment on a claim.'
      : move.text.trim() === '' ? 'A comment cannot be empty.' : 'This claim cannot be commented on now.';
  }
  if (forbidden && move.kind === 'remind') return 'Your role may not remind a claim.';
  if (move.kind === 'remind') {
    return 'This claim cannot be reminded: only an OPEN or PENDING claim can be reminded, once per day.';
  }
  if (move.kind === 'proof') {
    return 'This claim cannot be given a proof: a SETTLED or VOID claim, or one in a closed period, cannot.';
  }
  const needsProof = claim.proofs === 0
    ? ' A claim whose due is above the proof threshold needs a proof first.'
    : claim.proofReceipts === 0 || claim.proofPhotos === 0
    ? ' A claim whose due is above the proof threshold needs a proof of each of the sheet\'s proof kinds.' : '';
  if (move.kind === 'approve') {
    return claim.openedBy === user
      ? 'You opened this claim, so someone else must approve it.'
      : claim.editedBy === user
      ? 'You last edited this claim, so someone else must approve it.'
      : `This claim cannot be approved: only a steward or the person\'s approver can approve a PENDING claim.${needsProof}`;
  }
  if (move.kind === 'reassign') {
    return 'This claim cannot be reassigned: only a role allowed to reassign can move a DRAFT, OPEN or PENDING claim to another person.';
  }
  if (move.kind === 'resettle') {
    return 'This claim cannot be re-settled: only a steward can re-settle a SETTLED claim in an open period.';
  }
  if (move.kind === 'hold') {
    return 'This claim cannot be held or released: only an OPEN or PENDING claim can be.';
  }
  if (move.kind === 'waive') {
    return claim.waived
      ? 'This claim\'s late charge is already waived.'
      : 'This claim\'s late charge cannot be waived: only a steward can waive it, on an OPEN or PENDING claim.';
  }
  if (move.kind === 'defer') {
    return 'This claim cannot be deferred: only an OPEN claim in an open period can be deferred, to a date after today.';
  }
  if (move.kind === 'reject') return 'This claim cannot be rejected: only a steward or the person\'s approver can reject a PENDING claim.';
  if (forbidden && move.kind === 'assignReview') return 'Only a steward can assign a claim\'s review.';
  if (move.kind === 'assignReview') {
    return move.assignee.trim() === ''
      ? 'Name the user to assign this review to.'
      : 'This review cannot be assigned: only a claim in REVIEW can be assigned.';
  }
  if (move.kind === 'review') {
    return 'This claim cannot be reviewed: only a steward can review a claim in REVIEW, in an open period.';
  }
  if (move.status === 'SETTLED' && move.settleOn !== undefined && claim.status === 'OPEN') {
    return 'This claim cannot be settled as of that date: the date must be on or before today, and the claim must have been on the sheet then.';
  }
  if (move.status === 'SETTLED' && claim.openedBy === user) return 'You opened this claim, so someone else must settle it.';
  if (move.status === 'SETTLED' && claim.editedBy === user) return 'You last edited this claim, so someone else must settle it.';
  if (move.status === 'SETTLED' && claim.deferred) return 'This claim is deferred: it cannot be settled until its date.';
  if (move.status === 'SETTLED') return `This claim cannot be settled: its status or period does not allow it.${needsProof}`;
  if (move.status === 'VOID' && move.voidReason === undefined && claim.status !== 'SETTLED') {
    return 'This claim cannot be voided: choose a void reason from the sheet\'s list.';
  }
  if (move.status === 'VOID' && claim.status === 'SETTLED') {
    return 'This claim cannot be voided: only a steward can void a SETTLED claim, within 7 days of its settlement and in an open period.';
  }
  if (move.status === 'OPEN' && (claim.note ?? '').trim() === '') {
    return 'This claim cannot be opened: a claim whose due is above the note threshold needs a note first, and only a DRAFT claim in an open period can be opened.';
  }
  return 'That status change is not allowed.';
}

const NOT_EDITABLE = 'This claim cannot be edited: only a draft claim, not due by a date in a closed period, can be edited.';
const LOCKED = 'Another user is editing this claim: try again once they have saved or cancelled.';

/** Why the server refused to open a claim's editor, as the row shows it. */
function editRefusal(e: unknown): string {
  if (e instanceof HttpError && e.status === 403) return 'Your role may not edit a claim.';
  if (e instanceof HttpError && e.status === 423) return LOCKED;
  return NOT_EDITABLE;
}

/** Why a claim's editor cannot be opened, as far as the screen already knows (the server decides
 *  in the end): not a draft, in a closed period, or locked by another user's editor; null when it
 *  may be. */
function knownEditRefusal(c: Claim, user: string, periods: Period[]): string | null {
  if (c.status !== 'DRAFT' || periodOf(periods, c.dueBy)?.closed) return NOT_EDITABLE;
  if (c.lockedBy !== null && c.lockedBy !== user) return LOCKED;
  return null;
}

/** The claim's editor buttons, as {@link PersonClaims} runs them: `onEdit` opens the editor (it
 *  rejects when the server refuses the lock), `onCancel` closes it. */
type EditorControls = { editing: boolean; refusal: string | null; onEdit: () => Promise<unknown>; onCancel: () => void };

/** A claim's status and the buttons that change it, and its edit and cancel buttons; a change the
 *  server refuses shows an error. */
function ClaimStatusControls({ sheetId, user, claim, editor }: { sheetId: string; user: string; claim: Claim;
  editor: EditorControls }) {
  const [error, setError] = useState('');
  const [reason, setReason] = useState('');
  const [reviewUser, setReviewUser] = useState('');
  const [to, setTo] = useState('');
  const [deferUntil, setDeferUntil] = useState('');
  const [splitAmount, setSplitAmount] = useState('');
  const [partAmount, setPartAmount] = useState('');
  const [redateTo, setRedateTo] = useState('');
  const [dueByTo, setDueByTo] = useState('');
  const [inlineAmount, setInlineAmount] = useState('');
  const [voidReason, setVoidReason] = useState('');
  const [settleOn, setSettleOn] = useState('');
  const [proofKind, setProofKind] = useState('');
  const [commentText, setCommentText] = useState('');
  const [lineLabel, setLineLabel] = useState('');
  const [lineQty, setLineQty] = useState('');
  const [lineUnit, setLineUnit] = useState('');
  const [shareWith, setShareWith] = useState('');
  const [sharePct, setSharePct] = useState('');
  const voidReasons = useVoidReasons(sheetId).data ?? [];
  const people = usePeople(sheetId);
  const queryClient = useQueryClient();
  const once = useSubmitOnce();
  const base = `/api/sheets/${encodeURIComponent(sheetId)}/claims/${claim.id}`;
  const move = useMutation({
    mutationFn: (m: Move) =>
      m.kind === 'status'
        ? postJson<Claim>(`${base}/status`, { user, status: m.status, voidReason: m.voidReason ?? null,
            settleOn: m.settleOn ?? null })
        : m.kind === 'approve'
          ? postJson<Claim>(`${base}/approve`, { user })
          : m.kind === 'review'
          ? postJson<Claim>(`${base}/review`, { user })
          : m.kind === 'assignReview'
          ? postJson<Claim>(`${base}/assign-review`, { user, assignee: m.assignee })
          : m.kind === 'proof'
          ? postJson<Claim>(`${base}/proofs`, { user, kind: m.proofKind === '' ? null : m.proofKind })
          : m.kind === 'delete'
          ? postJson<Claim>(`${base}/delete`, { user })
          : m.kind === 'restore'
          ? postJson<Claim>(`${base}/restore`, { user })
          : m.kind === 'remind'
          ? postJson<Claim>(`${base}/remind`, { user })
          : m.kind === 'comment'
          ? postJson<Claim>(`${base}/comments`, { user, text: m.text })
          : m.kind === 'line'
          ? postJson<Claim>(`${base}/lines`, { user, label: m.label, qty: m.qty, unit: m.unit })
          : m.kind === 'resettle'
          ? postJson<Claim>(`${base}/resettle`, { user })
          : m.kind === 'share'
          ? postJson<Claim>(`${base}/share`, { user, personId: m.personId, share: m.share })
          : m.kind === 'waive'
          ? postJson<Claim>(`${base}/waive`, { user })
          : m.kind === 'hold'
          ? postJson<Claim>(`${base}/hold`, { user })
          : m.kind === 'defer'
          ? postJson<Claim>(`${base}/defer`, { user, until: m.until })
          : m.kind === 'dueBy'
          ? postJson<Claim>(`${base}/due-by`, { user, dueBy: m.dueBy })
          : m.kind === 'redate'
          ? postJson<Claim>(`${base}/redate`, { user, date: m.date })
          : m.kind === 'settlePart'
          ? postJson<Claim>(`${base}/settle-part`, { user, amount: m.amount })
          : m.kind === 'split'
          ? postJson<Claim>(`${base}/split`, { user, amount: m.amount })
          : m.kind === 'reassign'
            ? postJson<Claim>(`${base}/reassign`, { user, personId: m.personId })
            : postJson<Claim>(`${base}/reject`, { user, reason: m.reason }),
    onSuccess: async (_c, m) => {
      if (m.kind === 'reject') setReason('');
      if (m.kind === 'assignReview') setReviewUser('');
      if (m.kind === 'status' && m.status === 'VOID') setVoidReason('');
      if (m.kind === 'status' && m.status === 'SETTLED') setSettleOn('');
      if (m.kind === 'defer') setDeferUntil('');
      if (m.kind === 'split') setSplitAmount('');
      if (m.kind === 'settlePart') setPartAmount('');
      if (m.kind === 'redate') setRedateTo('');
      if (m.kind === 'dueBy') setDueByTo('');
      if (m.kind === 'comment') setCommentText('');
      if (m.kind === 'proof') setProofKind('');
      if (m.kind === 'share') {
        setShareWith('');
        setSharePct('');
      }
      if (m.kind === 'line') {
        setLineLabel('');
        setLineQty('');
        setLineUnit('');
      }
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
    },
    onError: (e, m) => setError(refusal(m, claim, user, e instanceof HttpError && e.status === 403)),
  });
  const run = (m: Move) => {
    setError('');
    once(() => move.mutateAsync(m));
  };
  const edit = useMutation({
    mutationFn: () => editor.onEdit(),
    onError: async (e) => {
      setError(editRefusal(e));
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
    },
  });
  /** Save a new amount in the row: the claim form's save, with the claim's other fields as they are. */
  const inline = useMutation({
    mutationFn: (amount: string) =>
      putJson<Claim>(base, { user, amount, date: claim.date, note: claim.note,
        corrects: claim.corrects === null ? null : String(claim.corrects), ref: claim.ref,
        tags: claim.tags.join(',') }),
    onSuccess: async () => {
      setInlineAmount('');
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
    },
    onError: async (e, amount) => {
      setError(
        e instanceof HttpError && e.status === 403
          ? 'Your role may not edit a claim.'
          : e instanceof HttpError && e.status === 423
          ? 'Another user is editing this claim: it cannot be saved until they have saved or cancelled.'
          : claim.status !== 'DRAFT'
          ? 'Only a draft claim can be edited. To change an open or pending claim, void it and add a new one.'
          : claim.lines.length > 0 && claim.amount !== amount.trim()
          ? 'This claim has lines: its amount is their total and cannot be typed.'
          : amount.startsWith('-')
            ? 'A negative amount is a correction: name the number of a settled claim of this person it corrects.'
            : NOT_EDITABLE,
      );
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
    },
  });
  return (
    <>
      <span data-testid="claim-status">{claim.status}</span>{' '}
      {ACTIONS.map((a) => (
        <span key={a.action}>
        <button
          type="button"
          data-testid={`claim-${a.action}`}
          disabled={move.isPending}
          onClick={() => {
            if (a.status === 'SETTLED') {
              run({ kind: 'status', status: 'SETTLED', settleOn: settleOn.trim() === '' ? undefined : settleOn.trim() });
              return;
            }
            if (a.status !== 'VOID') {
              run({ kind: 'status', status: a.status });
              return;
            }
            if (voidReasons.length > 0 && voidReason === '') {
              setError('Choose the reason for voiding this claim from the sheet\'s list.');
              return;
            }
            run({ kind: 'status', status: 'VOID', voidReason: voidReason === '' ? undefined : voidReason });
          }}
        >
          {a.label}
        </button>
        {a.status === 'SETTLED' && (
          <>
            {' '}
            <input
              type="date"
              aria-label="Settle as of"
              data-testid="claim-settle-date"
              value={settleOn}
              onChange={(e) => {
                setSettleOn(e.target.value);
                setError('');
              }}
            />
          </>
        )}{' '}
        </span>
      ))}{' '}
      <select
        aria-label="Void reason"
        data-testid="claim-void-reason"
        value={voidReason}
        onChange={(e) => {
          setVoidReason(e.target.value);
          setError('');
        }}
      >
        <option value="">Void reason…</option>
        {voidReasons.map((r) => (
          <option key={r.reason} value={r.reason}>
            {r.reason}
          </option>
        ))}
      </select>{' '}
      <button type="button" data-testid="claim-approve" disabled={move.isPending} onClick={() => run({ kind: 'approve' })}>
        Approve
      </button>{' '}
      <button type="button" data-testid="claim-review" disabled={move.isPending} onClick={() => run({ kind: 'review' })}>
        Review
      </button>{' '}
      reviewer <span data-testid="claim-review-assigned">{claim.reviewAssignee ?? ''}</span>{' '}
      <input
        aria-label="Assign review to"
        placeholder="Reviewer"
        data-testid="claim-review-user"
        value={reviewUser}
        onChange={(e) => {
          setReviewUser(e.target.value);
          setError('');
        }}
      />{' '}
      <button
        type="button"
        data-testid="claim-review-assign"
        disabled={move.isPending}
        onClick={() => {
          if (reviewUser.trim() === '') {
            setError('Name the user to assign this review to.');
            return;
          }
          run({ kind: 'assignReview', assignee: reviewUser.trim() });
        }}
      >
        Assign review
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
      <button type="button" data-testid="claim-delete" disabled={move.isPending} onClick={() => run({ kind: 'delete' })}>
        Delete
      </button>{' '}
      <button type="button" data-testid="claim-restore" disabled={move.isPending} onClick={() => run({ kind: 'restore' })}>
        Restore
      </button>{' '}
      proofs <span data-testid="claim-proofs">{claim.proofs}</span>{' '}
      (receipts <span data-testid="claim-proofs-receipt">{claim.proofReceipts}</span>,{' '}
      photos <span data-testid="claim-proofs-photo">{claim.proofPhotos}</span>){' '}
      <select data-testid="claim-proof-kind" aria-label="Proof kind" value={proofKind}
        onChange={(e) => { setError(''); setProofKind(e.target.value); }}>
        <option value="">(receipt)</option>
        <option value="receipt">receipt</option>
        <option value="photo">photo</option>
      </select>{' '}
      <button type="button" data-testid="claim-proof" disabled={move.isPending} onClick={() => run({ kind: 'proof', proofKind })}>
        Add proof
      </button>{' '}
      reminded <span data-testid="claim-reminded">{claim.remindedOn ?? ''}</span>{' '}
      <button type="button" data-testid="claim-remind" disabled={move.isPending} onClick={() => run({ kind: 'remind' })}>
        Remind
      </button>{' '}
      <span data-testid="claim-comments">
        {claim.comments.map((c, i) => (
          <span key={i} data-testid="claim-comments-line">
            {`${c.by} on ${c.on}: ${c.text}`}
          </span>
        ))}
      </span>{' '}
      <span data-testid="claim-lines">
        {claim.lines.map((l, i) => (
          <span key={i} data-testid="claim-lines-line">
            {`${l.label} ${l.qty} x ${l.unit}`}
          </span>
        ))}
      </span>{' '}
      <input
        data-testid="claim-line-label"
        aria-label="Line label"
        placeholder="Label"
        value={lineLabel}
        onChange={(e) => {
          setLineLabel(e.target.value);
          setError('');
        }}
      />{' '}
      <input
        data-testid="claim-line-qty"
        aria-label="Line quantity"
        placeholder="Qty"
        inputMode="numeric"
        value={lineQty}
        onChange={(e) => {
          setLineQty(e.target.value);
          setError('');
        }}
      />{' '}
      <input
        data-testid="claim-line-unit"
        aria-label="Line unit amount"
        placeholder="Unit"
        inputMode="decimal"
        value={lineUnit}
        onChange={(e) => {
          setLineUnit(e.target.value);
          setError('');
        }}
      />{' '}
      <button
        type="button"
        data-testid="claim-line-add"
        disabled={move.isPending}
        onClick={() => {
          if (lineLabel.trim() === '') {
            setError('A line needs a label.');
            return;
          }
          if (!/^\d+$/.test(lineQty.trim()) || Number(lineQty.trim()) < 1) {
            setError('A line\'s quantity is a whole number, at least 1.');
            return;
          }
          if (!/^\d+(\.\d{1,2})?$/.test(lineUnit.trim())) {
            setError('A line\'s unit amount is an amount with up to two decimals.');
            return;
          }
          run({ kind: 'line', label: lineLabel.trim(), qty: lineQty.trim(), unit: lineUnit.trim() });
        }}
      >
        Add line
      </button>{' '}
      <input
        data-testid="claim-comment-text"
        aria-label="Comment"
        value={commentText}
        onChange={(e) => {
          setCommentText(e.target.value);
          setError('');
        }}
      />{' '}
      <button
        type="button"
        data-testid="claim-comment-add"
        disabled={move.isPending}
        onClick={() => {
          if (commentText.trim() === '') {
            setError('A comment cannot be empty.');
            return;
          }
          run({ kind: 'comment', text: commentText });
        }}
      >
        Comment
      </button>{' '}
      shared with <span data-testid="claim-shares">
        {(claim.shares ?? [])
          .map((h) => `${(people.data ?? []).find((p) => p.id === h.personId)?.name ?? ''} ${h.share}`)
          .join(', ')}
      </span>{' '}
      <select
        aria-label="Share with"
        data-testid="claim-share-select"
        value={shareWith}
        onChange={(e) => {
          setShareWith(e.target.value);
          setError('');
        }}
      >
        <option value="">Share with…</option>
        {(people.data ?? []).map((p) => (
          <option key={p.id} value={String(p.id)}>
            {p.name}
          </option>
        ))}
      </select>{' '}
      <input
        aria-label="Share percent"
        placeholder="Share %"
        inputMode="decimal"
        data-testid="claim-share-pct"
        value={sharePct}
        onChange={(e) => {
          setSharePct(e.target.value);
          setError('');
        }}
      />{' '}
      <button
        type="button"
        data-testid="claim-share-add"
        disabled={move.isPending}
        onClick={() => {
          if (shareWith === '') {
            setError('Choose the person to share this claim with.');
            return;
          }
          const pct = sharePct.trim();
          if (!/^\d{1,3}(\.\d{1,2})?$/.test(pct) || hundredths(pct) <= 0n) {
            setError('Enter a share percent more than 0.00, with up to two decimals.');
            return;
          }
          run({ kind: 'share', personId: Number(shareWith), share: pct });
        }}
      >
        Share
      </button>{' '}
      held <span data-testid="claim-held">{claim.held ? 'yes' : 'no'}</span>{' '}
      <button
        type="button"
        data-testid="claim-hold"
        disabled={move.isPending}
        onClick={() => run({ kind: 'hold' })}
      >
        {claim.held ? 'Release' : 'Hold'}
      </button>{' '}
      waived <span data-testid="claim-waived">{claim.waived ? 'yes' : 'no'}</span>{' '}
      <button
        type="button"
        data-testid="claim-waive"
        disabled={move.isPending}
        onClick={() => run({ kind: 'waive' })}
      >
        Waive late charge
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
      <input
        type="date"
        aria-label="Set due-by to"
        data-testid="claim-due-by-new"
        value={dueByTo}
        onChange={(e) => {
          setDueByTo(e.target.value);
          setError('');
        }}
      />{' '}
      <button
        type="button"
        data-testid="claim-set-due-by"
        disabled={move.isPending}
        onClick={() => {
          if (!/^\d{4}-\d{2}-\d{2}$/.test(dueByTo)) {
            setError('Enter the new due-by for this claim.');
            return;
          }
          run({ kind: 'dueBy', dueBy: dueByTo });
        }}
      >
        Set due-by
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
      </button>{' '}
      <input
        aria-label="Part-settle amount"
        placeholder="Part-settle amount"
        inputMode="decimal"
        data-testid="claim-settle-part-amount"
        value={partAmount}
        onChange={(e) => {
          setPartAmount(e.target.value);
          setError('');
        }}
      />{' '}
      <button
        type="button"
        data-testid="claim-settle-part"
        disabled={move.isPending}
        onClick={() => {
          if (!AMOUNT.test(partAmount.trim())) {
            setError('Enter the amount to settle, with up to two decimals.');
            return;
          }
          run({ kind: 'settlePart', amount: partAmount.trim() });
        }}
      >
        Settle part
      </button>{' '}
      <button
        type="button"
        data-testid="claim-edit"
        disabled={edit.isPending}
        onClick={() => {
          if (editor.refusal !== null) {
            setError(editor.refusal);
            return;
          }
          setError('');
          once(() => edit.mutateAsync());
        }}
      >
        Edit
      </button>{' '}
      <input
        aria-label="New amount"
        placeholder="Amount"
        inputMode="decimal"
        data-testid="claim-inline-amount"
        value={inlineAmount}
        onChange={(e) => {
          setInlineAmount(e.target.value);
          setError('');
        }}
      />{' '}
      <button
        type="button"
        data-testid="claim-inline-save"
        disabled={inline.isPending}
        onClick={() => {
          setError('');
          const amount = inlineAmount.trim();
          if (!CLAIM_AMOUNT.test(amount)) {
            setError('Enter an amount with up to two decimals.');
            return;
          }
          once(() => inline.mutateAsync(amount));
        }}
      >
        Save amount
      </button>
      {editor.editing && (
        <button
          type="button"
          data-testid="claim-cancel"
          onClick={() => {
            setError('');
            editor.onCancel();
          }}
        >
          Cancel
        </button>
      )}
      {error && (
        <span role="alert" data-testid="claim-error">
          {error}
        </span>
      )}
    </>
  );
}

function ClaimsHead({ sheetId, user }: { sheetId: string; user: string }) {
  const shows = useShowsColumn(sheetId, user);
  return (
    <>
      {shows('claimed') && <th>Claimed</th>}
      <th>Claims</th>
    </>
  );
}

/** A person's claimed total, their claims (newest first), and the form that adds or edits one. */
function PersonClaims({ sheetId, user, person }: { sheetId: string; user: string; person: Person }) {
  const shows = useShowsColumn(sheetId, user);
  const claims = useClaims(sheetId);
  const mine = (claims.data ?? []).filter((c) => c.personId === person.id);
  const [editingId, setEditingId] = useState<number | undefined>(undefined);
  const [fields, setFields] = useState<Fields>(EMPTY);
  const [error, setError] = useState('');
  /** The claim whose editor is being opened (its lock asked for); the form submits nothing meanwhile. */
  const [opening, setOpening] = useState<number | undefined>(undefined);
  const periods = usePeriods(sheetId);
  const queryClient = useQueryClient();

  const base = `/api/sheets/${encodeURIComponent(sheetId)}`;
  const save = useMutation({
    mutationFn: (f: Fields) => {
      const corrects = f.corrects.trim();
      const ref = f.ref.trim();
      const body = { user, amount: f.amount.trim(), date: f.date || null, note: f.note,
        corrects: corrects === '' ? null : corrects, ref: ref === '' ? null : ref, tags: f.tags };
      return editingId === undefined
        ? postJson<Claim>(`${base}/people/${person.id}/claims`, body)
        : putJson<Claim>(`${base}/claims/${editingId}`, body);
    },
    onSuccess: async () => {
      setFields(EMPTY);
      setEditingId(undefined);
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
    },
    onError: (e, f) =>
      setError(
        e instanceof HttpError && e.status === 423
          ? 'Another user is editing this claim: it cannot be saved until they have saved or cancelled.'
          : editingId !== undefined && mine.find((c) => c.id === editingId)?.status !== 'DRAFT'
          ? 'Only a draft claim can be edited. To change an open or pending claim, void it and add a new one.'
          : editingId !== undefined && (mine.find((c) => c.id === editingId)?.lines.length ?? 0) > 0
          ? 'This claim has lines: its amount is their total and cannot be typed.'
          : f.amount.trim().startsWith('-')
            ? 'A negative amount is a correction: name the number of a settled claim of this person it corrects.'
            : f.ref.trim() !== '' && e instanceof HttpError && e.status === 409
            ? 'That reference is already used on the sheet, or the claim could not be saved.'
            : 'That claim could not be saved.',
      ),
  });

  const change = (f: Partial<Fields>) => {
    setFields((prev) => ({ ...prev, ...f }));
    setError('');
  };

  /** A DRAFT claim from a template: its amount and note as they are now, dated like a claim with
   *  no date, by every rule of the claim form (the server decides). */
  const templates = useTemplates(sheetId).data ?? [];
  const [template, setTemplate] = useState('');
  const fromTemplate = useMutation({
    mutationFn: (name: string) =>
      postJson<{ id: number }>(`${base}/people/${person.id}/claims/from-template`, { user, template: name }),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
    },
    onError: (e) =>
      setError(
        e instanceof HttpError && e.status === 403
          ? 'Your role may not add a claim.'
          : e instanceof HttpError && e.status === 404
          ? 'That template is no longer on the sheet.'
          : 'A claim could not be added from that template.',
      ),
  });

  const once = useSubmitOnce();
  const addFromTemplate = () => {
    setError('');
    if (template === '') {
      setError('Choose a template.');
      return;
    }
    once(() => fromTemplate.mutateAsync(template));
  };
  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    if (opening !== undefined) return;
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

  const fill = (c: Claim) => {
    setError('');
    setFields({ amount: c.amount, date: c.date, note: c.note, corrects: c.corrects === null ? '' : String(c.corrects),
      ref: c.ref ?? '', tags: c.tags.join(', ') });
    setEditingId(c.id);
  };

  /** Open a claim's editor: the server locks the claim for this user first, and refuses a claim
   *  that cannot be edited or that another user's editor locks (the promise then rejects). */
  const openEditor = async (c: Claim) => {
    setOpening(c.id);
    try {
      fill(await postJson<Claim>(`${base}/claims/${c.id}/lock`, { user }));
    } finally {
      setOpening(undefined);
    }
    await queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
  };

  /** Close the editor and release this user's lock on the claim. */
  const cancel = () => {
    const id = editingId;
    setError('');
    setFields(EMPTY);
    setEditingId(undefined);
    if (id !== undefined) {
      void postJson<Claim>(`${base}/claims/${id}/unlock`, { user })
        .catch(() => undefined)
        .then(() => queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }));
    }
  };

  // A claim this user still locks (the sheet re-loaded with its editor open) opens in the editor again.
  const restored = useRef(false);
  useEffect(() => {
    if (restored.current || claims.data === undefined) return;
    restored.current = true;
    const held = mine.find((c) => c.lockedBy === user && c.status === 'DRAFT');
    if (held !== undefined && editingId === undefined) fill(held);
  });

  return (
    <>
      {shows('claimed') && (
        <>
        <td data-testid="person-claimed">{sumAmounts(mine.filter((c) => countsForClaimed(c, person) && !isCorrection(c)).map((c) => c.amount))}</td>
        </>
      )}
      <td>
        {/* While an editor opens, its fields wait for the claim the lock returns: typing then would be overwritten. */}
        <form data-testid="claim-form" onSubmit={submit}>
          <input
            aria-label="Amount"
            placeholder="Amount"
            inputMode="decimal"
            data-testid="claim-form-amount"
            disabled={opening !== undefined}
            value={fields.amount}
            onChange={(e) => change({ amount: e.target.value })}
          />{' '}
          <input
            type="date"
            aria-label="Date"
            data-testid="claim-form-date"
            disabled={opening !== undefined}
            value={fields.date}
            onChange={(e) => change({ date: e.target.value })}
          />{' '}
          <input
            aria-label="Note"
            placeholder="Note"
            data-testid="claim-form-note"
            disabled={opening !== undefined}
            value={fields.note}
            onChange={(e) => change({ note: e.target.value })}
          />{' '}
          <input
            aria-label="Corrects claim number"
            placeholder="Corrects #"
            inputMode="numeric"
            data-testid="claim-form-corrects"
            disabled={opening !== undefined}
            value={fields.corrects}
            onChange={(e) => change({ corrects: e.target.value })}
          />{' '}
          <input
            aria-label="External reference"
            placeholder="Reference"
            data-testid="claim-form-ref"
            disabled={opening !== undefined}
            value={fields.ref}
            onChange={(e) => change({ ref: e.target.value })}
          />{' '}
          <input
            aria-label="Tags (comma separated)"
            placeholder="Tags"
            data-testid="claim-form-tags"
            disabled={opening !== undefined}
            value={fields.tags}
            onChange={(e) => change({ tags: e.target.value })}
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
        <select
          aria-label="Claim template"
          data-testid="claim-template-select"
          value={template}
          onChange={(e) => {
            setTemplate(e.target.value);
            setError('');
          }}
        >
          <option value="">Template…</option>
          {templates.map((t) => (
            <option key={t.name} value={t.name}>
              {t.name}
            </option>
          ))}
        </select>{' '}
        <button type="button" data-testid="claim-template-add" disabled={fromTemplate.isPending} onClick={addFromTemplate}>
          Add from template
        </button>
        <ul data-testid="claim-list">
          {mine.map((c) => (
            <li key={c.id} data-testid={`claim-row-${c.id}`}>
              <span data-testid="claim-number">{c.number ?? ''}</span>{' '}
              <span data-testid="claim-amount">{c.amount}</span>{' '}
              <span data-testid="claim-date">{c.date}</span>{' '}
              <span data-testid="claim-note">{c.note}</span>{' '}
              <span data-testid="claim-corrects">{c.corrects ?? ''}</span>{' '}
              <span data-testid="claim-ref">{c.ref ?? ''}</span>{' '}
              <span data-testid="claim-tags">{c.tags.join(', ')}</span>{' '}
              <span data-testid="claim-opened-by">{c.openedBy ?? ''}</span>{' '}
              <span data-testid="claim-batch">{c.settleBatch ?? ''}</span>{' '}
              <ClaimRow.Slot sheetId={sheetId} user={user} person={person} claim={c} />{' '}
              <ClaimStatusControls
                sheetId={sheetId}
                user={user}
                claim={c}
                editor={{ editing: editingId === c.id, refusal: knownEditRefusal(c, user, periods.data ?? []), onEdit: () => openEditor(c), onCancel: cancel }}
              />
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
 *  claim still counts; a retired person's open claims, deferred claims and corrections are left out). */
function ClaimedTotal({ sheetId }: { sheetId: string; user: string }) {
  const claims = useClaims(sheetId);
  const people = usePeople(sheetId);
  const byId = new Map((people.data ?? []).map((p) => [p.id, p]));
  return (
    <section data-testid="claims-rollup">
      <p>
        Claimed total:{' '}
        <strong data-testid="rollup-claimed-total">{sumAmounts(
            (claims.data ?? []).filter((c) => countsForClaimed(c, byId.get(c.personId)) && !isCorrection(c)).map((c) => c.amount),
          )}</strong>
      </p>
    </section>
  );
}

/** Whether a claim corrects another: a correction is left out of claimed (its due still counts). */
const isCorrection = (c: Claim): boolean => c.corrects !== null;

export const contributions = [
  PeopleHead.fill({ order: 20, Component: ClaimsHead }),
  PersonRow.fill({ order: 20, Component: PersonClaims }),
  SheetMain.fill({ order: 20, Component: ClaimedTotal }),
];
