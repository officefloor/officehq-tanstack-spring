import { Fragment, useEffect, useState } from 'react';
import type { FormEvent } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { useSingleMutation } from '../../query/useSingleMutation';
import { PersonColumnCells, PersonColumnHeads } from '../../slots/defs/personColumns';
import { asNumber, useSearchParam } from '../../url/useSearchParam';
import type { Person } from '../people/peopleQuery';
import { gradeOn, usePeople } from '../people/peopleQuery';
import { claimDue, useRates, claimRate } from '../rates/ratesQuery';
import { AMOUNT, SIGNED_AMOUNT, addClaim, addClaimLine, addProof, PROOF_KINDS, type ProofKind, claimAction, commentClaim, claimsKey, deferClaim, deferralShown, lockClaim, unlockClaim, isDeferred, reassignClaim, assignReviewClaim, shareClaim, redateClaim, setClaimDueBy, remindClaim, waiveClaim, holdClaim, splitClaim, settlePartClaim, tagsShown, toCents, updateClaim, updateClaimAmount, useClaims } from './claimsQuery';
import type { Claim, ClaimAction, ClaimInput } from './claimsQuery';
import { HttpError } from '../../api/http';
import { periodOf, usePeriods } from '../periods/periodsQuery';
import { policyVersionOn, useFloor, useLate, usePendingSla, useReviewSla, useRoles, useSettings } from '../settings/settingsQuery';
import { isReviewLate } from './reviewLate';
import { isPendingLate } from './pendingLate';
import { dueBy, isOverdue } from './overdue';
import { useSheet, useSheetToday } from '../sheet/sheetQuery';
import { selectClaim, useSelectedClaims } from './claimSelection';
import { useVoidReasons } from '../voidReasons/voidReasonsQuery';
import { useDelegations } from '../delegation/delegationQuery';
import { claimFromTemplate, useTemplates } from '../templates/templatesQuery';
import { ClaimTimeline } from '../audit/claimTimeline';

/** A claim's holders as the row shows them: <name> <share>, comma and space separated ('' for none). */
function sharesShown(claim: Claim, people: Person[]): string {
  return (claim.shares ?? [])
    .map((s) => `${people.find((p) => p.id === s.personId)?.name ?? ''} ${s.share}`)
    .join(', ');
}

// The "Claims" column of the people table: a person's claims, newest first, and the form that
// adds one (or saves the claim being edited — URL search param `editClaim`). The edit button asks the
// server for the claim's lock first: a viewer, a claim past DRAFT or in a closed period, and a claim
// another user is editing are refused there, and the refusal shows on the claim. Cancel releases the
// lock; a save releases it on the server.
function ClaimsCell({ person, sheetId, user }: { person: Person; sheetId: string; user: string }) {
  const claims = useClaims(sheetId, user);
  const rates = useRates(sheetId, user);
  const periods = usePeriods(sheetId, user);
  const floor = useFloor(sheetId, user);
  const today = useSheetToday(sheetId, user);
  const late = useLate(sheetId, user);
  const policyVersions = useSettings(sheetId, user).data?.policyVersions;
  const reviewSla = useReviewSla(sheetId, user);
  const pendingSla = usePendingSla(sheetId, user);
  const [editingId, setEditingId] = useSearchParam('editClaim', asNumber);
  const roles = useRoles(sheetId, user);
  const sheet = useSheet(sheetId, user);
  const delegations = useDelegations(sheetId, user);
  // A viewer acting for a steward (a delegation covering the sheet's today) acts as a steward, as the server rules.
  const isViewer =
    (roles.data ?? []).some((r) => r.user === user && r.role === 'viewer') &&
    !(delegations.data ?? []).some((d) => d.user === user && d.from <= today && today <= d.to);
  const selected = useSelectedClaims();
  const people = usePeople(sheetId, user, true);
  const mine = (claims.data ?? []).filter((c) => c.personId === person.id);
  const editing = mine.find((c) => c.id === editingId);
  // The claim whose edit the server refused (at the edit button, or its save), shown on that claim's row.
  const [refused, setRefused] = useState<{ id: number; message: string } | null>(null);
  // Bumped by each press of an edit button: that press is the next action on its row, so it clears
  // the row's own error from an earlier action.
  const [editPresses, setEditPresses] = useState(0);
  const editClaim = (id: number | undefined) => {
    setRefused(null);
    setEditingId(id);
  };
  const queryClient = useQueryClient();
  const LOCKED = 'Another user is editing this claim; try again once they save or cancel.';
  const cannotEdit = (c: Claim) =>
    c.status === 'DELETED'
      ? 'A deleted claim cannot be edited; restore it first.'
      : c.status !== 'DRAFT'
      ? `A ${c.status} claim cannot be edited; void it and add a new one.`
      : periodOf(periods.data, c.dueBy)?.closed && !periodOf(periods.data, c.dueBy)?.soft
        ? 'A claim in a closed period cannot be edited.'
        : null;
  const lock = useSingleMutation({
    mutationFn: (id: number) => lockClaim(sheetId, id, user),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
    onError: async (e, id) => {
      // The editor opened on the press closes again: the server refused the lock.
      setEditingId(undefined);
      const status = e instanceof HttpError ? e.status : 0;
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
      const now = queryClient.getQueryData<Claim[]>(claimsKey(sheetId))?.find((c) => c.id === id);
      setRefused({
        id,
        message:
          status === 403
            ? 'Your role may not edit a claim.'
            : status === 423
              ? LOCKED
              : (now && cannotEdit(now)) ??
                'This claim cannot be edited (its date is inside a closed period, or the sheet cannot change).',
      });
    },
  });
  // The edit button: a claim the screen already knows cannot be edited (past DRAFT, in a closed
  // period, or being edited by another user) is refused at once; otherwise the server is asked for
  // its lock. A refusal at once still re-reads the claims, so the next press sees the store's state.
  const pressEdit = (c: Claim) => {
    setRefused(null);
    setEditPresses((n) => n + 1);
    const known = isViewer
      ? 'Your role may not edit a claim.'
      : sheet.data?.archived
        ? 'An archived sheet cannot change.'
        : (cannotEdit(c) ?? (c.lockedBy !== null && c.lockedBy !== user ? LOCKED : null));
    if (known) {
      setRefused({ id: c.id, message: known });
      void queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
      return;
    }
    // The editor opens on the press; the server's lock is checked as it opens (and again by the
    // save), and a refusal closes it.
    setEditingId(c.id);
    lock.mutate(c.id);
  };
  // The in-row amount: a DRAFT claim's amount changed beside its edit button, by the claim form's
  // rules (its date, note and correction stay as stored); a refusal shows on the claim.
  const [inlineAmounts, setInlineAmounts] = useState<Record<number, string>>({});
  const inline = useSingleMutation({
    mutationFn: ({ id, amount }: { id: number; amount: string }) => updateClaimAmount(sheetId, id, amount, user),
    onSuccess: async (_claim, { id }) => {
      setInlineAmounts((m) => ({ ...m, [id]: '' }));
      if (editingId === id) setEditingId(undefined);
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
    },
    onError: async (e, { id }) => {
      const status = e instanceof HttpError ? e.status : 0;
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
      const now = queryClient.getQueryData<Claim[]>(claimsKey(sheetId))?.find((c) => c.id === id);
      setRefused({
        id,
        message:
          status === 403
            ? 'Your role may not edit a claim.'
            : status === 423
              ? LOCKED
              : status === 422
                ? 'An amount has up to two decimals (negative only for a correction).'
                : (now && cannotEdit(now)) ??
                  'This claim cannot be edited (its date is inside a closed period, or the sheet cannot change).',
      });
    },
  });
  const pressInlineSave = (c: Claim) => {
    setRefused(null);
    setEditPresses((n) => n + 1);
    const a = (inlineAmounts[c.id] ?? '').trim();
    const known = isViewer
      ? 'Your role may not edit a claim.'
      : sheet.data?.archived
        ? 'An archived sheet cannot change.'
        : !SIGNED_AMOUNT.test(a)
          ? 'An amount has up to two decimals (negative only for a correction).'
          : a.startsWith('-') && (c.corrects ?? null) === null
            ? 'A negative amount is a correction: only a correction may have one.'
            : (c.lines ?? []).length > 0 && toCents(a) !== toCents(c.amount)
              ? `A claim with lines has the amount of its lines (${c.amount}).`
            : (cannotEdit(c) ?? (c.lockedBy !== null && c.lockedBy !== user ? LOCKED : null));
    if (known) {
      setRefused({ id: c.id, message: known });
      void queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
      return;
    }
    inline.mutate({ id: c.id, amount: a });
  };
  const cancel = (id: number) => {
    editClaim(undefined);
    void unlockClaim(sheetId, id, user)
      .catch(() => undefined)
      .then(() => queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }));
  };

  return (
    <td>
      <ClaimForm
        key={editing ? `edit-${editing.id}` : 'add'}
        sheetId={sheetId}
        user={user}
        person={person}
        editing={editing}
        onDone={() => editClaim(undefined)}
        onFormChanged={() => setRefused(null)}
        onRefused={(id, message) => setRefused({ id, message })}
        onCancel={cancel}
      />
      <ul>
        {mine.map((c) => (
          <li key={c.id} data-testid={`claim-row-${c.id}`}>
            <input
              type="checkbox"
              data-testid="claim-select"
              aria-label="Select claim"
              checked={selected.has(c.id)}
              onChange={(e) => selectClaim(c.id, e.target.checked)}
            />{' '}
            <span data-testid="claim-number">{c.number ?? ''}</span>{' '}
            <span data-testid="claim-amount">{c.amount}</span>{' '}
            <span data-testid="claim-date">{c.date}</span>{' '}
            <span data-testid="claim-note">{c.note}</span>{' '}
            <span data-testid="claim-ref">{c.ref ?? ''}</span>{' '}
            <span data-testid="claim-tags">{tagsShown(c)}</span>{' '}
            <span data-testid="claim-due">{rates.data && floor && late ? claimDue(c, claimRate(rates.data, gradeOn(person, c.date), c), floor, late) : ''}</span>{' '}
            <span data-testid="claim-due-by">{dueBy(c)}</span>{' '}
            <span data-testid="claim-policy">{policyVersions ? policyVersionOn(policyVersions, c.date) : ''}</span>{' '}
            <span data-testid="claim-overdue">{today && late ? (isOverdue(c, today, late) ? 'yes' : 'no') : ''}</span>{' '}
            <span data-testid="claim-deferred">{today ? (deferralShown(c, today) ? 'yes' : 'no') : ''}</span>{' '}
            <span data-testid="claim-deferred-until">{c.deferredUntil ?? ''}</span>{' '}
            <span data-testid="claim-period">{periodOf(periods.data, c.dueBy)?.name ?? ''}</span>{' '}
            <span data-testid="claim-waived">{c.waived ? 'yes' : 'no'}</span>{' '}
            <span data-testid="claim-held">{c.held ? 'yes' : 'no'}</span>{' '}
            <span data-testid="claim-stated">{c.stated ? 'yes' : 'no'}</span>{' '}
            <span data-testid="claim-opened-by">{c.openedBy ?? ''}</span>{' '}
            <span data-testid="claim-corrects">{c.corrects ?? ''}</span>{' '}
            <span data-testid="claim-proofs">{c.proofs ?? 0}</span>{' '}
            (receipts <span data-testid="claim-proofs-receipt">{c.proofReceipts ?? 0}</span>, photos{' '}
            <span data-testid="claim-proofs-photo">{c.proofPhotos ?? 0}</span>){' '}
            <span data-testid="claim-split-from">{c.splitFrom ?? ''}</span>{' '}
            <span data-testid="claim-batch">{c.batch ?? ''}</span>{' '}
            <span data-testid="claim-reminded">{c.remindedOn ?? ''}</span>{' '}
            <span data-testid="claim-late-entry">{c.lateEntry ? 'yes' : 'no'}</span>{' '}
            <span data-testid="claim-shares">{sharesShown(c, people.data ?? [])}</span>{' '}
            <span data-testid="claim-review-assigned">{c.reviewAssignee ?? ''}</span>{' '}
            <span data-testid="claim-review-late">{today && reviewSla !== undefined ? (isReviewLate(c, today, reviewSla) ? 'yes' : 'no') : ''}</span>{' '}
            <span data-testid="claim-pending-late">{today && pendingSla !== undefined ? (isPendingLate(c, today, pendingSla) ? 'yes' : 'no') : ''}</span>{' '}
            <ClaimStatusActions
              sheetId={sheetId}
              user={user}
              claim={c}
              refused={refused?.id === c.id ? refused.message : ''}
              onAct={() => setRefused(null)}
              editPresses={editPresses}
            />{' '}
            <input
              data-testid="claim-inline-amount"
              aria-label="Amount"
              placeholder="Amount"
              inputMode="decimal"
              value={inlineAmounts[c.id] ?? ''}
              onChange={(e) => {
                const v = e.target.value;
                setInlineAmounts((m) => ({ ...m, [c.id]: v }));
                if (refused?.id === c.id) setRefused(null);
              }}
            />{' '}
            <button
              type="button"
              data-testid="claim-inline-save"
              disabled={inline.isPending}
              onClick={() => pressInlineSave(c)}
            >
              Save amount
            </button>{' '}
            {c.id === editing?.id ? (
              <button type="button" data-testid="claim-cancel" onClick={() => cancel(c.id)}>
                Cancel
              </button>
            ) : (
              <button
                type="button"
                data-testid="claim-edit"
                disabled={lock.isPending}
                onClick={() => pressEdit(c)}
              >
                Edit
              </button>
            )}
            <ClaimTimeline sheetId={sheetId} user={user} claimId={c.id} />
            <ol data-testid="claim-log">
              {(c.log ?? []).map((l, i) => (
                <li key={i} data-testid="claim-log-line">
                  {`${l.status} by ${l.by} on ${l.on} due=${l.due}`}
                </li>
              ))}
            </ol>
            <ol data-testid="claim-lines">
              {(c.lines ?? []).map((l, i) => (
                <li key={i} data-testid="claim-lines-line">
                  {`${l.label} ${l.qty} x ${l.unit}`}
                </li>
              ))}
            </ol>
            <ol data-testid="claim-comments">
              {(c.comments ?? []).map((m, i) => (
                <li key={i} data-testid="claim-comments-line">
                  {`${m.by} on ${m.on}: ${m.text}`}
                </li>
              ))}
            </ol>
          </li>
        ))}
      </ul>
    </td>
  );
}

const ACTIONS: { action: ClaimAction; label: string }[] = [
  { action: 'open', label: 'Open' },
  { action: 'settle', label: 'Settle' },
  { action: 'approve', label: 'Approve' },
  { action: 'reject', label: 'Reject' },
  { action: 'review', label: 'Review' },
  { action: 'void', label: 'Void' },
  { action: 'resettle', label: 'Re-settle' },
  { action: 'delete', label: 'Delete' },
  { action: 'restore', label: 'Restore' },
];

// A claim's status and the buttons that change it. Every button is always offered; the server
// refuses a change the claim's status does not allow (or its opener or last editor settling or approving it, or a
// clerk approving or rejecting it), and the refusal shows on the claim. A reject carries the reason
// typed beside it. A claim above the proof threshold with no proof cannot be settled or approved;
// a claim above the note threshold with an empty note cannot be opened;
// the proof button raises its proofs count by one, a proof of the kind chosen beside it (receipt when
// none is chosen); while the sheet's proof kinds are set, a claim above the proof threshold needs a
// proof of each listed kind too. The refusal shows on the claim — as does a refused edit of the claim (`refused`), cleared by the next action.
function ClaimStatusActions({
  sheetId,
  user,
  claim,
  refused,
  onAct,
  editPresses,
}: {
  sheetId: string;
  user: string;
  claim: Claim;
  refused: string;
  onAct: () => void;
  editPresses: number;
}) {
  const queryClient = useQueryClient();
  const [error, setError] = useState('');
  const [reason, setReason] = useState('');
  const [voidReason, setVoidReason] = useState('');
  const [settleOn, setSettleOn] = useState('');
  const voidReasons = useVoidReasons(sheetId, user);
  const people = usePeople(sheetId, user, true);
  const [reassignTo, setReassignTo] = useState('');
  const [shareWith, setShareWith] = useState('');
  const [reviewUser, setReviewUser] = useState('');
  const [sharePct, setSharePct] = useState('');
  const [deferTo, setDeferTo] = useState('');
  const [splitAmount, setSplitAmount] = useState('');
  const [partAmount, setPartAmount] = useState('');
  const [redateTo, setRedateTo] = useState('');
  const [dueByTo, setDueByTo] = useState('');
  const [commentText, setCommentText] = useState('');
  const [lineLabel, setLineLabel] = useState('');
  const [lineQty, setLineQty] = useState('');
  const [lineUnit, setLineUnit] = useState('');
  const today = useSheetToday(sheetId, user);
  useEffect(() => setError(''), [editPresses]);

  const move = useSingleMutation({
    mutationFn: (action: ClaimAction) => claimAction(sheetId, claim.id, action, user, reason.trim(), voidReason, settleOn.trim()),
    onSuccess: (_claim, action) => {
      if (action === 'reject') setReason('');
      if (action === 'settle') setSettleOn('');
      if (action === 'void') setVoidReason('');
      return queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
    },
    onError: (e, action) =>
      setError(
        action === 'settle' && settleOn.trim() !== '' && e instanceof HttpError && (e.status === 400 || e.status === 409)
          ? e.status === 400
            ? 'A claim can be settled only as of a date on or before the sheet’s today.'
            : 'This claim cannot be settled as of that date: it did not exist then, or it cannot be settled now.'
          : e instanceof HttpError && e.status === 403
          ? action === 'settle'
            ? 'This claim cannot be settled by you: your role may not settle claims, or you opened or last edited it.'
            : action === 'open'
              ? 'Your role may not open a claim.'
            : action === 'void'
              ? claim.status === 'SETTLED'
                ? 'Only a steward can void a settled claim.'
                : 'Your role may not void a claim.'
            : action === 'approve'
              ? 'Only a steward or the person’s approver who did not open or last edit the claim can approve it.'
            : action === 'review'
              ? 'Only a steward can review a claim.'
              : action === 'resettle'
                ? 'Only a steward can re-settle a claim.'
                : 'Only a steward or the person’s approver can reject a claim.'
          : e instanceof HttpError && e.status === 422 && action === 'void'
            ? 'Choose a reason from the list to void this claim.'
          : e instanceof HttpError && e.status === 409 && action === 'void' && voidReason !== ''
            ? `This claim cannot be voided with that reason, or a ${claim.status} claim cannot be voided.`
          : e instanceof HttpError && e.status === 400
            ? 'A rejection needs a reason.'
          : e instanceof HttpError && e.status === 422 && (action === 'settle' || action === 'approve')
            ? 'This claim is above the proof threshold: add a proof (one of each of the sheet’s proof kinds, when set) before it can be settled or approved.'
          : e instanceof HttpError && e.status === 422 && action === 'open'
            ? 'This claim is above the note threshold: give it a note before it can be opened.'
          : e instanceof HttpError && e.status === 409 && action === 'open' && claim.status === 'DRAFT'
            ? 'This claim cannot be opened: its period is closed, or its person already has as many open claims in its period as the period’s cap allows.'
            : action === 'settle' && isDeferred(claim, today)
              ? `A claim deferred until ${claim.deferredUntil} cannot be settled before then.`
            : action === 'void' && claim.status === 'SETTLED'
              ? 'A settled claim can be voided only within 7 days of its settlement, and not in a closed period.'
            : action === 'delete'
              ? 'Only a DRAFT claim outside a closed period can be deleted.'
            : action === 'restore'
              ? 'A deleted claim can be restored only on the day it was deleted.'
            : action === 'resettle' && claim.status === 'SETTLED'
              ? 'A claim in a closed period cannot be re-settled.'
              : `A ${claim.status} claim cannot change that way.`,
      ),
  });

  const reassign = useSingleMutation({
    mutationFn: (personId: number) => reassignClaim(sheetId, claim.id, personId, user),
    onSuccess: () => {
      setReassignTo('');
      return queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
    },
    onError: (e) =>
      setError(
        e instanceof HttpError && e.status === 403
          ? 'Your role may not reassign a claim.'
          : `This ${claim.status} claim cannot be moved to that person.`,
      ),
  });

  const share = useSingleMutation({
    mutationFn: ({ personId, pct }: { personId: number; pct: string }) => shareClaim(sheetId, claim.id, personId, pct, user),
    onSuccess: () => {
      setShareWith('');
      setSharePct('');
      return queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
    },
    onError: (e) =>
      setError(
        e instanceof HttpError && e.status === 403
          ? 'Your role may not share a claim.'
          : e instanceof HttpError && e.status === 409
            ? `A ${claim.status} claim cannot be shared.`
            : 'This claim cannot be shared that way: not with its own person or someone already holding a share, and its shares may not total more than 100.00.',
      ),
  });

  const assignReview = useSingleMutation({
    mutationFn: (assignee: string) => assignReviewClaim(sheetId, claim.id, assignee, user),
    onSuccess: () => {
      setReviewUser('');
      return queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
    },
    onError: (e) =>
      setError(
        e instanceof HttpError && e.status === 403
          ? 'Only a steward can assign a claim for review.'
          : e instanceof HttpError && e.status === 400
            ? 'Name the user to review the claim.'
            : `Only a REVIEW claim can be assigned for review; this one is ${claim.status}.`,
      ),
  });

  const [proofKind, setProofKind] = useState<ProofKind | ''>('');
  const proof = useSingleMutation({
    mutationFn: (kind: ProofKind | '') => addProof(sheetId, claim.id, user, kind),
    onSuccess: () => {
      setProofKind('');
      return queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
    },
    onError: () =>
      setError(
        claim.status === 'SETTLED' || claim.status === 'VOID'
          ? `A ${claim.status} claim cannot gain a proof.`
          : 'This claim cannot gain a proof (its date is inside a closed period).',
      ),
  });

  const comment = useSingleMutation({
    mutationFn: (text: string) => commentClaim(sheetId, claim.id, text, user),
    onSuccess: () => {
      setCommentText('');
      return queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
    },
    onError: (e) =>
      setError(
        e instanceof HttpError && e.status === 403
          ? 'Your role may not comment a claim.'
          : e instanceof HttpError && e.status === 422
            ? 'A comment cannot be empty.'
            : 'This claim cannot be commented now.',
      ),
  });

  const addLine = useSingleMutation({
    mutationFn: (line: { label: string; qty: number; unit: string }) => addClaimLine(sheetId, claim.id, line, user),
    onSuccess: () => {
      setLineLabel('');
      setLineQty('');
      setLineUnit('');
      return queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
    },
    onError: async (e) => {
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
      setError(
        e instanceof HttpError && e.status === 403
          ? 'Your role may not edit a claim.'
          : e instanceof HttpError && e.status === 423
            ? 'Another user is editing this claim; try again once they save or cancel.'
            : e instanceof HttpError && (e.status === 422 || e.status === 400)
              ? 'A line needs a label, a whole quantity of at least 1 and a unit amount with up to two decimals (not on a correction).'
              : claim.status !== 'DRAFT'
                ? `A ${claim.status} claim cannot gain a line; only a DRAFT one can.`
                : 'This claim cannot gain a line (it is in a closed period, or the sheet cannot change).',
      );
    },
  });

  const remind = useSingleMutation({
    mutationFn: () => remindClaim(sheetId, claim.id, user),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
    onError: (e) =>
      setError(
        e instanceof HttpError && e.status === 403
          ? 'Your role may not remind a claim.'
          : claim.status !== 'OPEN' && claim.status !== 'PENDING'
            ? `A ${claim.status} claim cannot be reminded; only an OPEN or PENDING one can.`
            : 'This claim was already reminded today.',
      ),
  });

  const waive = useSingleMutation({
    mutationFn: () => waiveClaim(sheetId, claim.id, user),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
    onError: (e) =>
      setError(
        e instanceof HttpError && e.status === 403
          ? "Only a steward can waive a claim's late charge."
          : claim.status !== 'OPEN' && claim.status !== 'PENDING'
            ? `A ${claim.status} claim's late charge cannot be waived; only an OPEN or PENDING one's can.`
            : "This claim's late charge is already waived.",
      ),
  });

  const hold = useSingleMutation({
    mutationFn: () => holdClaim(sheetId, claim.id, user),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
    onError: (e) =>
      setError(
        e instanceof HttpError && e.status === 403
          ? 'Your role may not hold or release a claim.'
          : claim.status !== 'OPEN' && claim.status !== 'PENDING'
            ? `A ${claim.status} claim cannot be held or released; only an OPEN or PENDING one can.`
            : 'This claim could not be held or released.',
      ),
  });

  const defer = useSingleMutation({
    mutationFn: (until: string) => deferClaim(sheetId, claim.id, until, user),
    onSuccess: () => {
      setDeferTo('');
      return queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
    },
    onError: (e) =>
      setError(
        e instanceof HttpError && e.status === 422
          ? "A claim is deferred to a date after the sheet's today."
          : claim.status !== 'OPEN'
            ? `A ${claim.status} claim cannot be deferred; only an OPEN one can.`
            : 'This claim cannot be deferred (its date is inside a closed period).',
      ),
  });

  const split = useSingleMutation({
    mutationFn: (amount: string) => splitClaim(sheetId, claim.id, amount, user),
    onSuccess: () => {
      setSplitAmount('');
      return queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
    },
    onError: (e) =>
      setError(
        e instanceof HttpError && e.status === 403
          ? 'Your role may not open a claim, so it may not split one.'
          : e instanceof HttpError && e.status === 422
            ? "The amount split off must be more than 0.00 and less than the claim's amount."
            : claim.status !== 'OPEN'
              ? `A ${claim.status} claim cannot be split; only an OPEN one can.`
              : isDeferred(claim, today)
                ? 'A deferred claim cannot be split.'
                : 'This claim cannot be split (its date is inside a closed period).',
      ),
  });

  const settlePart = useSingleMutation({
    mutationFn: (amount: string) => settlePartClaim(sheetId, claim.id, amount, user),
    onSuccess: () => {
      setPartAmount('');
      return queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
    },
    onError: async (e) => {
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
      setError(
        e instanceof HttpError && e.status === 403
          ? 'You may not part-settle this claim (your role, or you opened or last edited it).'
          : e instanceof HttpError && e.status === 422
            ? "The amount must be more than 0.00 and less than the claim's amount, and a claim above the proof threshold needs its proofs."
            : claim.status !== 'OPEN'
              ? `A ${claim.status} claim cannot be part-settled; only an OPEN one can.`
              : 'This claim cannot be part-settled now.',
      );
    },
  });

  const redate = useSingleMutation({
    mutationFn: (date: string) => redateClaim(sheetId, claim.id, date, user),
    onSuccess: () => {
      setRedateTo('');
      return queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
    },
    onError: (e) =>
      setError(
        e instanceof HttpError && e.status === 403
          ? 'Only a steward can re-date a claim.'
          : claim.status !== 'OPEN' && claim.status !== 'PENDING'
            ? `A ${claim.status} claim cannot be re-dated; only an OPEN or PENDING one can.`
            : "This claim cannot be re-dated to that date (a closed period, or after the person's retirement).",
      ),
  });

  const setDueBy = useSingleMutation({
    mutationFn: (date: string) => setClaimDueBy(sheetId, claim.id, date, user),
    onSuccess: () => {
      setDueByTo('');
      return queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
    },
    onError: (e) =>
      setError(
        e instanceof HttpError && e.status === 403
          ? "Only a steward can set a claim's due-by."
          : claim.status !== 'DRAFT' && claim.status !== 'OPEN' && claim.status !== 'PENDING'
            ? `A ${claim.status} claim's due-by cannot be set; only a DRAFT, OPEN or PENDING one's can.`
            : "This claim's due-by cannot be set to that date (a closed period).",
      ),
  });

  return (
    <>
      <span data-testid="claim-status">{claim.status}</span>{' '}
      <input
        data-testid="claim-reject-reason"
        aria-label="Reject reason"
        placeholder="Reject reason"
        value={reason}
        onChange={(e) => {
          setReason(e.target.value);
          setError('');
        }}
      />{' '}
      {(voidReasons.data ?? []).length > 0 && (
        <>
          <select
            data-testid="claim-void-reason"
            aria-label="Void reason"
            value={voidReason}
            onChange={(e) => {
              setVoidReason(e.target.value);
              setError('');
            }}
          >
            <option value="">Void reason…</option>
            {(voidReasons.data ?? []).map((v) => (
              <option key={v.id} value={v.reason}>
                {v.reason}
              </option>
            ))}
          </select>{' '}
        </>
      )}
      {ACTIONS.map(({ action, label }) => (
        <Fragment key={action}>
        {action === 'settle' && (
          <>
            <input
              data-testid="claim-settle-date"
              type="date"
              aria-label="Settle as of"
              value={settleOn}
              onChange={(e) => {
                setSettleOn(e.target.value);
                setError('');
              }}
            />{' '}
          </>
        )}
        <button
          type="button"
          data-testid={`claim-${action}`}
          disabled={move.isPending}
          onClick={() => {
            setError('');
            onAct();
            if (action === 'reject' && reason.trim() === '') {
              setError('A rejection needs a reason.');
              return;
            }
            if (action === 'void' && voidReason === '' && (voidReasons.data ?? []).length > 0) {
              setError('Choose a reason from the list to void this claim.');
              return;
            }
            move.mutate(action);
          }}
        >
          {label}
        </button>
        </Fragment>
      ))}
      <select
        data-testid="claim-reassign-to"
        aria-label="Reassign to"
        value={reassignTo}
        onChange={(e) => {
          setReassignTo(e.target.value);
          setError('');
        }}
      >
        <option value="">Move to…</option>
        {(people.data ?? [])
          .filter((p) => p.id !== claim.personId)
          .map((p) => (
            <option key={p.id} value={String(p.id)}>
              {p.name}
            </option>
          ))}
      </select>{' '}
      <button
        type="button"
        data-testid="claim-reassign"
        disabled={reassign.isPending}
        onClick={() => {
          setError('');
          onAct();
          if (reassignTo === '') {
            setError('Choose the person to move the claim to.');
            return;
          }
          reassign.mutate(Number(reassignTo));
        }}
      >
        Reassign
      </button>{' '}
      <input
        data-testid="claim-review-user"
        aria-label="Reviewer"
        placeholder="Reviewer"
        value={reviewUser}
        onChange={(e) => {
          setReviewUser(e.target.value);
          setError('');
        }}
      />{' '}
      <button
        type="button"
        data-testid="claim-review-assign"
        disabled={assignReview.isPending}
        onClick={() => {
          setError('');
          onAct();
          const assignee = reviewUser.trim();
          if (assignee === '') {
            setError('Name the user to review the claim.');
            return;
          }
          assignReview.mutate(assignee);
        }}
      >
        Assign review
      </button>{' '}
      <select
        data-testid="claim-share-select"
        aria-label="Share with"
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
        data-testid="claim-share-pct"
        aria-label="Share percent"
        placeholder="Share %"
        inputMode="decimal"
        value={sharePct}
        onChange={(e) => {
          setSharePct(e.target.value);
          setError('');
        }}
      />{' '}
      <button
        type="button"
        data-testid="claim-share-add"
        disabled={share.isPending}
        onClick={() => {
          setError('');
          onAct();
          const pct = sharePct.trim();
          if (shareWith === '') {
            setError('Choose the person to share the claim with.');
            return;
          }
          if (!AMOUNT.test(pct) || toCents(pct) <= 0) {
            setError('A share is more than 0.00, with up to two decimals.');
            return;
          }
          share.mutate({ personId: Number(shareWith), pct });
        }}
      >
        Share
      </button>{' '}
      <select
        data-testid="claim-proof-kind"
        value={proofKind}
        onChange={(e) => {
          setProofKind(e.target.value as ProofKind | '');
          setError('');
        }}
      >
        <option value="">kind (receipt)</option>
        {PROOF_KINDS.map((k) => (
          <option key={k} value={k}>
            {k}
          </option>
        ))}
      </select>{' '}
      <button
        type="button"
        data-testid="claim-proof"
        disabled={proof.isPending}
        onClick={() => {
          setError('');
          onAct();
          proof.mutate(proofKind);
        }}
      >
        Add proof
      </button>{' '}
      <button
        type="button"
        data-testid="claim-remind"
        disabled={remind.isPending}
        onClick={() => {
          setError('');
          onAct();
          remind.mutate();
        }}
      >
        Remind
      </button>{' '}
      <button
        type="button"
        data-testid="claim-waive"
        disabled={waive.isPending}
        onClick={() => {
          setError('');
          onAct();
          waive.mutate();
        }}
      >
        Waive late charge
      </button>{' '}
      <button
        type="button"
        data-testid="claim-hold"
        disabled={hold.isPending}
        onClick={() => {
          setError('');
          onAct();
          hold.mutate();
        }}
      >
        {claim.held ? 'Release' : 'Hold'}
      </button>{' '}
      <input
        type="date"
        data-testid="claim-defer-date"
        aria-label="Defer until"
        value={deferTo}
        onChange={(e) => {
          setDeferTo(e.target.value);
          setError('');
        }}
      />{' '}
      <button
        type="button"
        data-testid="claim-defer"
        disabled={defer.isPending}
        onClick={() => {
          setError('');
          onAct();
          const until = deferTo.trim();
          if (!/^\d{4}-\d{2}-\d{2}$/.test(until)) {
            setError('Choose the date to defer the claim until.');
            return;
          }
          defer.mutate(until);
        }}
      >
        Defer
      </button>{' '}
      <input
        data-testid="claim-split-amount"
        aria-label="Split amount"
        placeholder="Split amount"
        inputMode="decimal"
        value={splitAmount}
        onChange={(e) => {
          setSplitAmount(e.target.value);
          setError('');
        }}
      />{' '}
      <button
        type="button"
        data-testid="claim-split"
        disabled={split.isPending}
        onClick={() => {
          setError('');
          onAct();
          const a = splitAmount.trim();
          if (!AMOUNT.test(a) || toCents(a) <= 0 || toCents(a) >= toCents(claim.amount)) {
            setError("The amount split off must be more than 0.00 and less than the claim's amount.");
            return;
          }
          split.mutate(a);
        }}
      >
        Split
      </button>{' '}
      <input
        data-testid="claim-settle-part-amount"
        aria-label="Part-settle amount"
        placeholder="Part-settle amount"
        inputMode="decimal"
        value={partAmount}
        onChange={(e) => {
          setPartAmount(e.target.value);
          setError('');
        }}
      />{' '}
      <button
        type="button"
        data-testid="claim-settle-part"
        disabled={settlePart.isPending}
        onClick={() => {
          setError('');
          onAct();
          const a = partAmount.trim();
          if (!AMOUNT.test(a) || toCents(a) <= 0 || toCents(a) >= toCents(claim.amount)) {
            setError("The amount settled must be more than 0.00 and less than the claim's amount.");
            return;
          }
          settlePart.mutate(a);
        }}
      >
        Settle part
      </button>{' '}
      <input
        type="date"
        data-testid="claim-date-new"
        aria-label="New date"
        value={redateTo}
        onChange={(e) => {
          setRedateTo(e.target.value);
          setError('');
        }}
      />{' '}
      <button
        type="button"
        data-testid="claim-redate"
        disabled={redate.isPending}
        onClick={() => {
          setError('');
          onAct();
          const date = redateTo.trim();
          if (!/^\d{4}-\d{2}-\d{2}$/.test(date)) {
            setError('Choose the new date for the claim.');
            return;
          }
          redate.mutate(date);
        }}
      >
        Re-date
      </button>{' '}
      <input
        type="date"
        data-testid="claim-due-by-new"
        aria-label="New due-by"
        value={dueByTo}
        onChange={(e) => {
          setDueByTo(e.target.value);
          setError('');
        }}
      />{' '}
      <button
        type="button"
        data-testid="claim-set-due-by"
        disabled={setDueBy.isPending}
        onClick={() => {
          setError('');
          onAct();
          const date = dueByTo.trim();
          if (!/^\d{4}-\d{2}-\d{2}$/.test(date)) {
            setError('Choose the new due-by for the claim.');
            return;
          }
          setDueBy.mutate(date);
        }}
      >
        Set due-by
      </button>{' '}
      <input
        type="text"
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
        disabled={comment.isPending}
        onClick={() => {
          setError('');
          onAct();
          const text = commentText.trim();
          if (text === '') {
            setError('A comment cannot be empty.');
            return;
          }
          comment.mutate(text);
        }}
      >
        Comment
      </button>{' '}
      <input
        type="text"
        data-testid="claim-line-label"
        aria-label="Line label"
        placeholder="Line label"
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
        placeholder="Unit amount"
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
        disabled={addLine.isPending}
        onClick={() => {
          setError('');
          onAct();
          const label = lineLabel.trim();
          const qty = lineQty.trim();
          const unit = lineUnit.trim();
          if (label === '') {
            setError('A line needs a label.');
            return;
          }
          if (!/^\d+$/.test(qty) || Number(qty) < 1) {
            setError('A line\'s quantity is a whole number, at least 1.');
            return;
          }
          if (!AMOUNT.test(unit)) {
            setError('A line\'s unit amount has up to two decimals.');
            return;
          }
          addLine.mutate({ label, qty: Number(qty), unit });
        }}
      >
        Add line
      </button>{' '}
      {(error || refused) && (
        <span data-testid="claim-error" role="alert">
          {error || refused}
        </span>
      )}
    </>
  );
}

function ClaimForm({
  sheetId,
  user,
  person,
  editing,
  onDone,
  onFormChanged,
  onRefused,
  onCancel,
}: {
  sheetId: string;
  user: string;
  person: Person;
  editing?: Claim;
  onDone: () => void;
  onFormChanged: () => void;
  onRefused: (claimId: number, message: string) => void;
  /** Close the editor without saving (and release the claim's lock). */
  onCancel: (claimId: number) => void;
}) {
  const queryClient = useQueryClient();
  const [amount, setAmount] = useState(editing?.amount ?? '');
  const [date, setDate] = useState(editing?.date ?? '');
  const [note, setNote] = useState(editing?.note ?? '');
  const [corrects, setCorrects] = useState(editing?.corrects ?? '');
  const [ref, setRef] = useState(editing?.ref ?? '');
  const [tags, setTags] = useState(editing ? tagsShown(editing) : '');
  const [error, setError] = useState('');
  // The template a claim is added from (by name): a DRAFT claim with its amount and note as they are now.
  const templates = useTemplates(sheetId, user, !editing);
  const [template, setTemplate] = useState('');

  const fromTemplate = useSingleMutation({
    mutationFn: (name: string) => claimFromTemplate(sheetId, person.id, name, user),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
    onError: (e) =>
      setError(
        e instanceof HttpError && e.status === 404
          ? 'That template is not on this sheet.'
          : e instanceof HttpError && e.status === 403
            ? 'Your role may not add a claim.'
            : 'The claim could not be added from the template (its date may fall in a closed period, or the person is retired then).',
      ),
  });

  const addFromTemplate = () => {
    setError('');
    onFormChanged();
    if (template === '') {
      setError('Choose a template to add a claim from.');
      return;
    }
    fromTemplate.mutate(template);
  };

  const save = useSingleMutation({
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
        setCorrects('');
        setRef('');
        setTags('');
      }
    },
    onError: async (e) => {
      if (editing && e instanceof HttpError && e.status === 423) {
        onRefused(editing.id, 'Another user is editing this claim; try again once they save or cancel.');
        return;
      }
      if (editing && e instanceof HttpError && e.status === 409) {
        // Re-read the claims: a claim past DRAFT cannot be edited, and that refusal shows on the claim.
        await queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
        const now = queryClient.getQueryData<Claim[]>(claimsKey(sheetId))?.find((c) => c.id === editing.id);
        if (now && now.status !== 'DRAFT') {
          onRefused(editing.id, now.status === 'DELETED'
            ? 'A deleted claim cannot be edited; restore it first.'
            : `A ${now.status} claim cannot be edited; void it and add a new one.`);
          return;
        }
      }
      setError(
        e instanceof HttpError && e.status === 409 && ref.trim() !== ''
          ? 'The claim could not be saved: its reference may already be used on this sheet (or the claim is refused for another reason).'
          : e instanceof HttpError && e.status === 422
          ? 'A correction must name a settled claim of this person, and only a negative amount is a correction.'
          : 'The claim could not be saved.',
      );
    },
  });

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    onFormChanged();
    const a = amount.trim();
    if (!SIGNED_AMOUNT.test(a)) {
      setError('An amount has up to two decimals (negative only for a correction).');
      return;
    }
    if (editing && (editing.lines ?? []).length > 0 && toCents(a) !== toCents(editing.amount)) {
      // A claim with lines takes its amount from them: no save of this editor could type one, so
      // the editor closes (its lock released) and the refusal shows on the claim, leaving the
      // form back to adding.
      onCancel(editing.id);
      onRefused(editing.id, `A claim with lines has the amount of its lines (${editing.amount}); it cannot be typed.`);
      return;
    }
    const k = corrects.trim();
    if (k !== '' && !/^\S{1,220}$/.test(k)) {
      setError('Corrects is the number of a settled claim.');
      return;
    }
    if (a.startsWith('-') && k === '') {
      setError('A negative amount is a correction: name the number of the settled claim it corrects.');
      return;
    }
    const rf = ref.trim();
    if (rf.length > 200) {
      setError('A reference has at most 200 characters.');
      return;
    }
    const tg = tags.trim();
    if (tg.length > 1000) {
      setError('Tags have at most 1000 characters.');
      return;
    }
    save.mutate({ amount: a, date: date.trim() || null, note, corrects: k === '' ? null : k, ref: rf === '' ? null : rf, tags: tg === '' ? null : tg });
  };

  const edited = <T,>(set: (v: T) => void) => (v: T) => {
    set(v);
    setError('');
    onFormChanged();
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
      <input
        data-testid="claim-form-corrects"
        aria-label="Corrects claim number"
        placeholder="Corrects no."
        value={corrects}
        onChange={(e) => edited(setCorrects)(e.target.value)}
      />{' '}
      <input
        data-testid="claim-form-ref"
        aria-label="External reference"
        placeholder="Reference"
        value={ref}
        onChange={(e) => edited(setRef)(e.target.value)}
      />{' '}
      <input
        data-testid="claim-form-tags"
        aria-label="Tags"
        placeholder="Tags (comma separated)"
        value={tags}
        onChange={(e) => edited(setTags)(e.target.value)}
      />{' '}
      <button type="submit" data-testid="claim-form-submit" disabled={save.isPending}>
        {editing ? 'Save claim' : 'Add claim'}
      </button>
      {!editing && (
        <>
          {' '}
          <select
            data-testid="claim-template-select"
            aria-label="Template"
            value={template}
            onChange={(e) => edited(setTemplate)(e.target.value)}
          >
            <option value="">Template…</option>
            {(templates.data ?? []).map((t) => (
              <option key={t.id} value={t.name}>
                {t.name}
              </option>
            ))}
          </select>{' '}
          <button
            type="button"
            data-testid="claim-template-add"
            disabled={fromTemplate.isPending}
            onClick={addFromTemplate}
          >
            Add from template
          </button>
        </>
      )}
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
