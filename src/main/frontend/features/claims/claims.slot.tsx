import { useEffect, useRef, useState, type FormEvent } from 'react';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { HttpError } from '../../api/http';
import { PersonHead, PersonRow } from '../../slots/defs/personRow';
import { gradeOn, usePeople } from '../people/usePeople';
import { periodOf, usePeriods } from '../periods/usePeriods';
import { money, useClaimDue, useOverdueFrom } from '../rates/useRates';
import { useSheetToday } from '../sheet/useSheet';
import { useSession } from '../session/useSession';
import { policyVersionOn, useRoles, useSettings } from '../access/useAccess';
import { useVoidReasons } from '../voidreasons/useVoidReasons';
import { useClaimFromTemplate, useTemplates } from '../templates/useTemplates';
import { selectClaim, useClaimSelection } from './useClaimSelection';
import { claimed, dueBy, heldIdsOf, isOverdue, isPendingLate, isReviewLate, useClaimAction, useAddProof, useClaims, PROOF_KINDS, type ProofKind, useInlineAmount, useLockClaim, useUnlockClaim, useDeferClaim, useRemindClaim, useWaiveClaim, useHoldClaim, useCommentClaim, useShareClaim, useAddClaimLine, useReassignClaim, useRedateClaim, useSetDueBy, useAssignReview, useSaveClaim, useSplitClaim, useSettlePart, type Claim, type ClaimAction } from './useClaims';
import { Fig } from '../locale/Fig';
import { ClaimTimeline } from '../auditview/ClaimTimeline';
import { useColumnShown } from '../columns/useColumns';

function ClaimedHead({ sheetId }: { sheetId: string }) {
  if (!useColumnShown(sheetId, 'claimed')) return null;
  return <th>Claimed</th>;
}

/** The person's claimed: the sum of their OPEN and SETTLED claims' amounts (only the SETTLED ones
 *  while they are on hold), leaving out claims that correct another. */
function PersonClaimed({ sheetId, personId }: { sheetId: string; personId: number }) {
  const claims = useClaims(sheetId);
  const heldIds = heldIdsOf(usePeople(sheetId).data ?? []);
  const mine = (claims.data ?? []).filter((c) => c.personId === personId);
  if (!useColumnShown(sheetId, 'claimed')) return null;
  return <td data-testid="person-claimed"><Fig v={claimed(mine, heldIds)} /></td>;
}

const LOCKED = 'Another user is editing this claim: it is locked until they save or cancel.';
const NOT_EDITABLE =
  'Only a draft claim whose due-by is outside any closed period can be edited. To change an open claim, void it and add a new one.';

const ACTIONS: { action: ClaimAction; label: string }[] = [
  { action: 'open', label: 'Open' },
  { action: 'settle', label: 'Settle' },
  { action: 'void', label: 'Void' },
  { action: 'approve', label: 'Approve' },
  { action: 'review', label: 'Review' },
  { action: 'delete', label: 'Delete' },
  { action: 'restore', label: 'Restore' },
];

/**
 * One claim: its values, its status, its edit (or cancel) button and the buttons that open, settle
 * or void it. A change its status does not allow is refused with the claim's error, which is
 * cleared by the next action on the row.
 */
function ClaimRow({
  sheetId,
  claim: c,
  due,
  editing,
  onEdit,
  onCancel,
  onEditRefused,
  formStamp,
}: {
  sheetId: string;
  claim: Claim;
  due: string;
  editing: boolean;
  onEdit: () => void;
  onCancel: () => void;
  /** The server refused the lock of an editor opened at once: close it. */
  onEditRefused: () => void;
  /** Moves on each time the person's claim form is changed or submitted: the next action on the
   *  row, which clears a refused edit's error. */
  formStamp: number;
}) {
  const change = useClaimAction(sheetId, c.id);
  const changeOnce = useSubmitOnce(change);
  // only a draft whose due-by is outside any closed period, not locked by another user's open editor, can be
  // edited: pressing edit on any other claim is refused with the claim's error and takes no lock
  const [editRefused, setEditRefused] = useState(false);
  const [editRefusal, setEditRefusal] = useState('');
  useEffect(() => {
    if (formStamp > 0) setEditRefused(false);
  }, [formStamp]);
  const lock = useLockClaim(sheetId, c.id);
  const lockOnce = useSubmitOnce(lock);
  const me = useSession().data?.user ?? null;
  const myRole = (useRoles(sheetId).data ?? []).find((r) => r.user === me)?.role.toLowerCase();
  // a claim belongs to the period containing its due-by (as fixed when it was created)
  const period = periodOf(usePeriods(sheetId).data ?? [], c.dueBy);
  // due by the date fixed when it was created; overdue when OPEN and that is before the sheet's today
  const today = useSheetToday(sheetId);
  const settings = useSettings(sheetId).data;
  const reviewSla = settings?.reviewSla;
  const pendingSla = settings?.pendingSla;
  // the grace days of the person's grade on the claim's date put off when it is overdue
  const owner = (usePeople(sheetId).data ?? []).find((p) => p.id === c.personId);
  const overdueFrom = useOverdueFrom(sheetId)(c, gradeOn(owner, c.date));
  const selected = useClaimSelection(sheetId).has(c.id);
  const [reason, setReason] = useState('');
  const voidReasons = useVoidReasons(sheetId).data ?? [];
  const [voidReason, setVoidReason] = useState('');
  const reassign = useReassignClaim(sheetId, c.id);
  const reassignOnce = useSubmitOnce(reassign);
  const others = (usePeople(sheetId).data ?? []).filter((p) => p.id !== c.personId);
  const [moveTo, setMoveTo] = useState('');
  const [lastAction, setLastAction] = useState<ClaimAction | null>(null);
  const defer = useDeferClaim(sheetId, c.id);
  const deferOnce = useSubmitOnce(defer);
  const [deferUntil, setDeferUntil] = useState('');
  const remind = useRemindClaim(sheetId, c.id);
  const remindOnce = useSubmitOnce(remind);
  const waive = useWaiveClaim(sheetId, c.id);
  const waiveOnce = useSubmitOnce(waive);
  const hold = useHoldClaim(sheetId, c.id);
  const holdOnce = useSubmitOnce(hold);
  const comment = useCommentClaim(sheetId, c.id);
  const commentOnce = useSubmitOnce(comment);
  const [commentText, setCommentText] = useState('');
  const share = useShareClaim(sheetId, c.id);
  const shareOnce = useSubmitOnce(share);
  const [shareWith, setShareWith] = useState('');
  const [sharePct, setSharePct] = useState('');
  const everyone = usePeople(sheetId).data ?? [];
  const resetForShare = () => {
    setEditRefused(false);
    change.reset();
    reassign.reset();
    defer.reset();
    remind.reset();
    waive.reset();
    hold.reset();
    comment.reset();
    proof.reset();
    split.reset();
    settlePart.reset();
    redate.reset();
    setDue.reset();
    assign.reset();
    inline.reset();
    addLine.reset();
    share.reset();
  };
  const addLine = useAddClaimLine(sheetId, c.id);
  const addLineOnce = useSubmitOnce(addLine);
  const [lineLabel, setLineLabel] = useState('');
  const [lineQty, setLineQty] = useState('');
  const [lineUnit, setLineUnit] = useState('');
  const proof = useAddProof(sheetId, c.id);
  const proofOnce = useSubmitOnce(proof);
  const [proofKind, setProofKind] = useState<ProofKind | ''>('');
  const split = useSplitClaim(sheetId, c.id);
  const splitOnce = useSubmitOnce(split);
  const [splitAmount, setSplitAmount] = useState('');
  const settlePart = useSettlePart(sheetId, c.id);
  const settlePartOnce = useSubmitOnce(settlePart);
  const [settlePartAmount, setSettlePartAmount] = useState('');
  const redate = useRedateClaim(sheetId, c.id);
  const redateOnce = useSubmitOnce(redate);
  const [newDate, setNewDate] = useState('');
  const setDue = useSetDueBy(sheetId, c.id);
  const setDueOnce = useSubmitOnce(setDue);
  const [newDueBy, setNewDueBy] = useState('');
  const assign = useAssignReview(sheetId, c.id);
  const assignOnce = useSubmitOnce(assign);
  const [reviewUser, setReviewUser] = useState('');
  const inline = useInlineAmount(sheetId, c.id);
  const inlineOnce = useSubmitOnce(inline);
  const [inlineAmount, setInlineAmount] = useState('');
  // the date a settle is taken as of (blank: the sheet's today)
  const [settleOn, setSettleOn] = useState('');
  const run = (action: ClaimAction) => {
    setEditRefused(false);
    setLastAction(action);
    reassign.reset();
    defer.reset();
    remind.reset();
    waive.reset();
    hold.reset();
    comment.reset();
    proof.reset();
    split.reset();
    settlePart.reset();
    redate.reset();
    setDue.reset();
    assign.reset();
    inline.reset();
    addLine.reset();
    share.reset();
    changeOnce({
      action,
      reason: action === 'reject' ? reason : action === 'void' ? voidReason : undefined,
      on: action === 'settle' ? settleOn.trim() : undefined,
    }, {
      onSuccess: () => {
        if (action === 'reject') setReason('');
        if (action === 'settle') setSettleOn('');
      },
    });
  };
  return (
    <li data-testid={`claim-row-${c.id}`}>
      <input
        type="checkbox"
        data-testid="claim-select"
        aria-label="Select claim"
        checked={selected}
        onChange={(e) => selectClaim(sheetId, c.id, e.target.checked)}
      />{' '}
      <span data-testid="claim-amount"><Fig v={c.amount} /></span>{' '}
      <span data-testid="claim-date">{c.date}</span>{' '}
      <span data-testid="claim-period">{period?.name ?? ''}</span>{' '}
      <span data-testid="claim-note">{c.note}</span>{' '}
      <span data-testid="claim-due"><Fig v={due} /></span>{' '}
      policy <span data-testid="claim-policy">{policyVersionOn(settings, c.date)}</span>{' '}
      <span data-testid="claim-status">{c.status}</span>{' '}
      due by <span data-testid="claim-due-by">{dueBy(c)}</span>{' '}
      overdue <span data-testid="claim-overdue">{isOverdue(c, today, overdueFrom) ? 'yes' : 'no'}</span>{' '}
      review late <span data-testid="claim-review-late">{isReviewLate(c, today, reviewSla) ? 'yes' : 'no'}</span>{' '}
      pending late <span data-testid="claim-pending-late">{isPendingLate(c, today, pendingSla) ? 'yes' : 'no'}</span>{' '}
      batch <span data-testid="claim-batch">{c.settleBatch ?? ''}</span>{' '}
      ref <span data-testid="claim-ref">{c.ref ?? ''}</span>{' '}
      tags <span data-testid="claim-tags">{(c.tags ?? []).join(', ')}</span>{' '}
      corrects <span data-testid="claim-corrects">{c.corrects ?? ''}</span>{' '}
      #<span data-testid="claim-number">{c.number ?? ''}</span>{' '}
      opened by <span data-testid="claim-opened-by">{c.openedBy ?? ''}</span>{' '}
      stated <span data-testid="claim-stated">{c.stated ? 'yes' : 'no'}</span>{' '}
      deferred <span data-testid="claim-deferred">{c.deferred ? 'yes' : 'no'}</span>{' '}
      until <span data-testid="claim-deferred-until">{c.deferredUntil ?? ''}</span>{' '}
      reminded <span data-testid="claim-reminded">{c.reminded ?? ''}</span>{' '}
      proofs <span data-testid="claim-proofs">{c.proofs}</span>{' '}
      (receipt <span data-testid="claim-proofs-receipt">{c.receiptProofs}</span>,{' '}
      photo <span data-testid="claim-proofs-photo">{c.photoProofs}</span>){' '}
      <select
        data-testid="claim-proof-kind"
        aria-label="Proof kind"
        value={proofKind}
        onChange={(e) => {
          setProofKind(e.target.value as ProofKind | '');
          proof.reset();
        }}
      >
        <option value="">kind (receipt)</option>
        {PROOF_KINDS.map((k) => (
          <option key={k} value={k}>{k}</option>
        ))}
      </select>{' '}
      split from <span data-testid="claim-split-from">{c.splitFrom ?? ''}</span>{' '}
      held <span data-testid="claim-held">{c.held ? 'yes' : 'no'}</span>{' '}
      review assigned <span data-testid="claim-review-assigned">{c.reviewAssignee ?? ''}</span>{' '}
      waived <span data-testid="claim-waived">{c.waived ? 'yes' : 'no'}</span>{' '}
      late entry <span data-testid="claim-late-entry">{c.lateEntry ? 'yes' : 'no'}</span>{' '}
      <button
        type="button"
        data-testid="claim-proof"
        disabled={proof.isPending}
        onClick={() => {
          setEditRefused(false);
          change.reset();
          reassign.reset();
          defer.reset();
          remind.reset();
          waive.reset();
          hold.reset();
          comment.reset();
          proof.reset();
          split.reset();
          settlePart.reset();
          redate.reset();
          setDue.reset();
          assign.reset();
          inline.reset();
          addLine.reset();
          share.reset();
          proofOnce(proofKind || undefined, { onSuccess: () => setProofKind('') });
        }}
      >
        Add proof
      </button>{' '}
      {editing ? (
        <button
          type="button"
          data-testid="claim-cancel"
          onClick={() => {
            change.reset();
            reassign.reset();
            defer.reset();
            remind.reset();
            waive.reset();
            hold.reset();
            comment.reset();
            proof.reset();
            split.reset();
            settlePart.reset();
            redate.reset();
            setDue.reset();
            assign.reset();
          inline.reset();
          addLine.reset();
          share.reset();
            setEditRefused(false);
            onCancel();
          }}
        >
          Cancel
        </button>
      ) : (
        <button
          type="button"
          data-testid="claim-edit"
          onClick={() => {
            change.reset();
            reassign.reset();
            defer.reset();
            remind.reset();
            waive.reset();
            hold.reset();
            comment.reset();
            proof.reset();
            split.reset();
            settlePart.reset();
            redate.reset();
            setDue.reset();
            assign.reset();
          inline.reset();
          addLine.reset();
          share.reset();
            setEditRefused(false);
            lock.reset();
            // what the screen already knows is refused at once, taking no lock
            const lockedByOther = c.lockedBy !== null && c.lockedBy !== me;
            if (c.status !== 'DRAFT' || period?.closed || lockedByOther) {
              setEditRefusal(lockedByOther && c.status === 'DRAFT' && !period?.closed ? LOCKED : NOT_EDITABLE);
              setEditRefused(true);
              return;
            }
            // otherwise the editor opens at once and the server takes the lock; a viewer's press
            // waits for the server, which refuses it
            const viewer = myRole === 'viewer';
            if (!viewer) onEdit();
            lockOnce(undefined, {
              onSuccess: () => {
                if (viewer) onEdit();
              },
              onError: (error) => {
                setEditRefusal(
                  error instanceof HttpError && error.status === 403
                    ? 'Your role may not edit a claim.'
                    : error instanceof HttpError && error.status === 423
                      ? LOCKED
                      : NOT_EDITABLE,
                );
                setEditRefused(true);
                if (!viewer) onEditRefused();
              },
            });
          }}
        >
          Edit
        </button>
      )}{' '}
      <input
        data-testid="claim-inline-amount"
        aria-label="New amount"
        placeholder="amount 0.00"
        value={inlineAmount}
        onChange={(e) => {
          setInlineAmount(e.target.value);
          setEditRefused(false);
          change.reset();
          reassign.reset();
          defer.reset();
          remind.reset();
          waive.reset();
          hold.reset();
          comment.reset();
          proof.reset();
          split.reset();
          settlePart.reset();
          redate.reset();
          setDue.reset();
          assign.reset();
          inline.reset();
          addLine.reset();
          share.reset();
        }}
      />{' '}
      <button
        type="button"
        data-testid="claim-inline-save"
        disabled={inline.isPending}
        onClick={() => {
          setEditRefused(false);
          change.reset();
          reassign.reset();
          defer.reset();
          remind.reset();
          waive.reset();
          hold.reset();
          comment.reset();
          proof.reset();
          split.reset();
          settlePart.reset();
          redate.reset();
          setDue.reset();
          assign.reset();
          inline.reset();
          addLine.reset();
          share.reset();
          inlineOnce(inlineAmount, { onSuccess: () => setInlineAmount('') });
        }}
      >
        Save amount
      </button>{' '}
      <input
        data-testid="claim-settle-date"
        placeholder="settle as of yyyy-mm-dd"
        aria-label="Settle as of"
        value={settleOn}
        onChange={(e) => {
          setSettleOn(e.target.value);
          change.reset();
        }}
      />{' '}
      {ACTIONS.map(({ action, label }) => (
        <button
          key={action}
          type="button"
          data-testid={`claim-${action}`}
          disabled={change.isPending}
          onClick={() => run(action)}
        >
          {label}
        </button>
      ))}{' '}
      {voidReasons.length > 0 && (
        <select
          data-testid="claim-void-reason"
          aria-label="Void reason"
          value={voidReason}
          onChange={(e) => {
            setVoidReason(e.target.value);
            change.reset();
          }}
        >
          <option value="">(void reason)</option>
          {voidReasons.map((r) => (
            <option key={r.reason} value={r.reason}>
              {r.reason}
            </option>
          ))}
        </select>
      )}{' '}
      <button type="button" data-testid="claim-resettle" disabled={change.isPending} onClick={() => run('resettle')}>
        Re-settle
      </button>{' '}
      <input
        data-testid="claim-reject-reason"
        placeholder="reason"
        value={reason}
        onChange={(e) => {
          setReason(e.target.value);
          change.reset();
          reassign.reset();
          defer.reset();
          remind.reset();
          waive.reset();
          hold.reset();
          comment.reset();
          proof.reset();
          split.reset();
          settlePart.reset();
          redate.reset();
          setDue.reset();
          assign.reset();
          inline.reset();
          addLine.reset();
          share.reset();
        }}
      />{' '}
      <button type="button" data-testid="claim-reject" disabled={change.isPending} onClick={() => run('reject')}>
        Reject
      </button>
      <input
        data-testid="claim-defer-date"
        placeholder="defer until yyyy-mm-dd"
        value={deferUntil}
        onChange={(e) => {
          setDeferUntil(e.target.value);
          change.reset();
          reassign.reset();
          defer.reset();
          remind.reset();
          waive.reset();
          hold.reset();
          comment.reset();
          proof.reset();
          split.reset();
          settlePart.reset();
          redate.reset();
          setDue.reset();
          assign.reset();
          inline.reset();
          addLine.reset();
          share.reset();
        }}
      />{' '}
      <button
        type="button"
        data-testid="claim-defer"
        disabled={defer.isPending}
        onClick={() => {
          setEditRefused(false);
          change.reset();
          reassign.reset();
          defer.reset();
          remind.reset();
          waive.reset();
          hold.reset();
          comment.reset();
          proof.reset();
          split.reset();
          settlePart.reset();
          redate.reset();
          setDue.reset();
          assign.reset();
          inline.reset();
          addLine.reset();
          share.reset();
          deferOnce(deferUntil, { onSuccess: () => setDeferUntil('') });
        }}
      >
        Defer
      </button>{' '}
      <button
        type="button"
        data-testid="claim-remind"
        disabled={remind.isPending}
        onClick={() => {
          setEditRefused(false);
          change.reset();
          reassign.reset();
          defer.reset();
          remind.reset();
          waive.reset();
          hold.reset();
          comment.reset();
          proof.reset();
          split.reset();
          settlePart.reset();
          redate.reset();
          setDue.reset();
          assign.reset();
          inline.reset();
          addLine.reset();
          share.reset();
          remindOnce(undefined);
        }}
      >
        Remind
      </button>{' '}
      <button
        type="button"
        data-testid="claim-waive"
        disabled={waive.isPending}
        onClick={() => {
          setEditRefused(false);
          change.reset();
          reassign.reset();
          defer.reset();
          remind.reset();
          waive.reset();
          hold.reset();
          comment.reset();
          proof.reset();
          split.reset();
          settlePart.reset();
          redate.reset();
          setDue.reset();
          assign.reset();
          inline.reset();
          addLine.reset();
          share.reset();
          waiveOnce(undefined);
        }}
      >
        Waive late charge
      </button>{' '}
      <button
        type="button"
        data-testid="claim-hold"
        disabled={hold.isPending}
        onClick={() => {
          setEditRefused(false);
          change.reset();
          reassign.reset();
          defer.reset();
          remind.reset();
          waive.reset();
          hold.reset();
          comment.reset();
          proof.reset();
          split.reset();
          settlePart.reset();
          redate.reset();
          setDue.reset();
          assign.reset();
          inline.reset();
          addLine.reset();
          share.reset();
          holdOnce(undefined);
        }}
      >
        {c.held ? 'Release' : 'Hold'}
      </button>{' '}
      <select
        data-testid="claim-reassign-to"
        aria-label="Move to"
        value={moveTo}
        onChange={(e) => {
          setMoveTo(e.target.value);
          change.reset();
          reassign.reset();
          defer.reset();
          remind.reset();
          waive.reset();
          hold.reset();
          comment.reset();
          proof.reset();
          split.reset();
          settlePart.reset();
          redate.reset();
          setDue.reset();
          assign.reset();
          inline.reset();
          addLine.reset();
          share.reset();
        }}
      >
        <option value="">move to…</option>
        {others.map((p) => (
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
          setEditRefused(false);
          change.reset();
          reassign.reset();
          defer.reset();
          remind.reset();
          waive.reset();
          hold.reset();
          comment.reset();
          proof.reset();
          split.reset();
          settlePart.reset();
          redate.reset();
          setDue.reset();
          assign.reset();
          inline.reset();
          addLine.reset();
          share.reset();
          if (moveTo === '') return;
          reassignOnce(Number(moveTo));
        }}
      >
        Move
      </button>
      <input
        data-testid="claim-split-amount"
        placeholder="split off 0.00"
        value={splitAmount}
        onChange={(e) => {
          setSplitAmount(e.target.value);
          setEditRefused(false);
          change.reset();
          reassign.reset();
          defer.reset();
          remind.reset();
          waive.reset();
          hold.reset();
          comment.reset();
          proof.reset();
          split.reset();
          settlePart.reset();
          redate.reset();
          setDue.reset();
          assign.reset();
          inline.reset();
          addLine.reset();
          share.reset();
        }}
      />{' '}
      <button
        type="button"
        data-testid="claim-split"
        disabled={split.isPending}
        onClick={() => {
          setEditRefused(false);
          change.reset();
          reassign.reset();
          defer.reset();
          remind.reset();
          waive.reset();
          hold.reset();
          comment.reset();
          proof.reset();
          split.reset();
          settlePart.reset();
          redate.reset();
          setDue.reset();
          assign.reset();
          inline.reset();
          addLine.reset();
          share.reset();
          splitOnce(splitAmount, { onSuccess: () => setSplitAmount('') });
        }}
      >
        Split
      </button>
      <input
        data-testid="claim-settle-part-amount"
        placeholder="settle part 0.00"
        value={settlePartAmount}
        onChange={(e) => {
          setSettlePartAmount(e.target.value);
          setEditRefused(false);
          change.reset();
          reassign.reset();
          defer.reset();
          remind.reset();
          waive.reset();
          hold.reset();
          comment.reset();
          proof.reset();
          split.reset();
          settlePart.reset();
          redate.reset();
          setDue.reset();
          assign.reset();
          inline.reset();
          addLine.reset();
          share.reset();
        }}
      />{' '}
      <button
        type="button"
        data-testid="claim-settle-part"
        disabled={settlePart.isPending}
        onClick={() => {
          setEditRefused(false);
          change.reset();
          reassign.reset();
          defer.reset();
          remind.reset();
          waive.reset();
          hold.reset();
          comment.reset();
          proof.reset();
          split.reset();
          settlePart.reset();
          redate.reset();
          setDue.reset();
          assign.reset();
          inline.reset();
          addLine.reset();
          share.reset();
          settlePartOnce(settlePartAmount, { onSuccess: () => setSettlePartAmount('') });
        }}
      >
        Settle part
      </button>
      <input
        data-testid="claim-date-new"
        placeholder="new date yyyy-mm-dd"
        value={newDate}
        onChange={(e) => {
          setNewDate(e.target.value);
          setEditRefused(false);
          change.reset();
          reassign.reset();
          defer.reset();
          remind.reset();
          waive.reset();
          hold.reset();
          comment.reset();
          proof.reset();
          split.reset();
          settlePart.reset();
          redate.reset();
          setDue.reset();
          assign.reset();
          inline.reset();
          addLine.reset();
          share.reset();
        }}
      />{' '}
      <button
        type="button"
        data-testid="claim-redate"
        disabled={redate.isPending}
        onClick={() => {
          setEditRefused(false);
          change.reset();
          reassign.reset();
          defer.reset();
          remind.reset();
          waive.reset();
          hold.reset();
          comment.reset();
          proof.reset();
          split.reset();
          settlePart.reset();
          redate.reset();
          setDue.reset();
          assign.reset();
          inline.reset();
          addLine.reset();
          share.reset();
          redateOnce(newDate, { onSuccess: () => setNewDate('') });
        }}
      >
        Re-date
      </button>{' '}
      <input
        data-testid="claim-due-by-new"
        placeholder="new due-by yyyy-mm-dd"
        value={newDueBy}
        onChange={(e) => {
          setNewDueBy(e.target.value);
          setEditRefused(false);
          change.reset();
          reassign.reset();
          defer.reset();
          remind.reset();
          waive.reset();
          hold.reset();
          comment.reset();
          proof.reset();
          split.reset();
          settlePart.reset();
          redate.reset();
          setDue.reset();
          assign.reset();
          inline.reset();
          addLine.reset();
          share.reset();
        }}
      />{' '}
      <button
        type="button"
        data-testid="claim-set-due-by"
        disabled={setDue.isPending}
        onClick={() => {
          setEditRefused(false);
          change.reset();
          reassign.reset();
          defer.reset();
          remind.reset();
          waive.reset();
          hold.reset();
          comment.reset();
          proof.reset();
          split.reset();
          settlePart.reset();
          redate.reset();
          setDue.reset();
          assign.reset();
          inline.reset();
          addLine.reset();
          share.reset();
          setDueOnce(newDueBy, { onSuccess: () => setNewDueBy('') });
        }}
      >
        Set due-by
      </button>{' '}
      <input
        data-testid="claim-review-user"
        placeholder="assign review to"
        value={reviewUser}
        onChange={(e) => {
          setReviewUser(e.target.value);
          resetForShare();
        }}
      />{' '}
      <button
        type="button"
        data-testid="claim-review-assign"
        disabled={assign.isPending}
        onClick={() => {
          resetForShare();
          assignOnce(reviewUser, { onSuccess: () => setReviewUser('') });
        }}
      >
        Assign review
      </button>
      {assign.isError && (
        <p role="alert" data-testid="claim-error">
          {assign.error instanceof HttpError && assign.error.status === 403
            ? 'Only a steward can assign a claim\'s review.'
            : assign.error instanceof HttpError && assign.error.status === 409
              ? 'Only a claim in review can have its review assigned.'
              : 'Enter the user to assign the review to.'}
        </p>
      )}
      {inline.isError && (
        <p role="alert" data-testid="claim-error">
          {inline.error instanceof HttpError && inline.error.status === 403
            ? 'Your role may not edit a claim.'
            : inline.error instanceof HttpError && inline.error.status === 423
              ? LOCKED
              : inline.error instanceof HttpError && inline.error.status === 409
                ? NOT_EDITABLE
                : inline.error instanceof HttpError && inline.error.status === 422
                  ? "The claim is dated after the person's retirement date."
                  : 'The amount must be a number with up to two decimals; a negative amount is a correction, made in the claim form.'}
        </p>
      )}
      {redate.isError && (
        <p role="alert" data-testid="claim-error">
          {redate.error instanceof HttpError && redate.error.status === 403
            ? 'Only a steward can re-date a claim.'
            : redate.error instanceof HttpError && redate.error.status === 422
              ? "The new date is after the person's retirement date."
              : 'Only an open or pending claim whose due-by is outside any closed period can be re-dated, to a date (yyyy-mm-dd).'}
        </p>
      )}
      {setDue.isError && (
        <p role="alert" data-testid="claim-error">
          {setDue.error instanceof HttpError && setDue.error.status === 403
            ? "Only a steward can set a claim's due-by."
            : "Only a draft, open or pending claim's due-by can be set, to a date (yyyy-mm-dd) outside any closed period, while its due-by is outside one too."}
        </p>
      )}
      {split.isError && (
        <p role="alert" data-testid="claim-error">
          {split.error instanceof HttpError && split.error.status === 403
            ? 'Your role may not open a claim, so it may not split one.'
            : 'Only an open claim (not pending, deferred or settled) whose due-by is outside any closed period can be split, by an amount (up to two decimals) more than 0.00 and less than its own.'}
        </p>
      )}
      {settlePart.isError && (
        <p role="alert" data-testid="claim-error">
          {settlePart.error instanceof HttpError && settlePart.error.status === 403
            ? 'Your role may not split or settle this claim, or you opened or last edited it.'
            : settlePart.error instanceof HttpError && settlePart.error.status === 422
              ? 'The claim needs a proof before any part of it can be settled.'
              : 'Only an open claim (not pending, deferred or settled) whose due-by is outside any closed period can be part-settled, by an amount (up to two decimals) more than 0.00 and less than its own.'}
        </p>
      )}
      {proof.isError && (
        <p role="alert" data-testid="claim-error">
          Only a claim that is neither settled nor voided, whose due-by is outside any closed period, can take a proof.
        </p>
      )}
      {addLine.isError && (
        <p role="alert" data-testid="claim-error">
          {addLine.error instanceof HttpError && addLine.error.status === 400
            ? 'A line needs a label, a whole quantity of at least 1 and a unit amount with up to two decimals.'
            : addLine.error instanceof HttpError && addLine.error.status === 423
              ? LOCKED
              : addLine.error instanceof HttpError && addLine.error.status === 409
                ? 'Only a draft claim whose due-by is outside any closed period can take a line.'
                : 'The line was refused: a viewer, an archived sheet or the as-of view cannot change anything.'}
        </p>
      )}
      {comment.isError && (
        <p role="alert" data-testid="claim-error">
          {comment.error instanceof HttpError && comment.error.status === 400
            ? 'A comment cannot be empty.'
            : 'The comment was refused: a viewer, an archived sheet or the as-of view cannot change anything.'}
        </p>
      )}
      {hold.isError && (
        <p role="alert" data-testid="claim-error">
          {hold.error instanceof HttpError && hold.error.status === 409
            ? 'Only an open or pending claim can be held or released.'
            : 'The hold was refused: a viewer, an archived sheet or the as-of view cannot change anything.'}
        </p>
      )}
      {waive.isError && (
        <p role="alert" data-testid="claim-error">
          {waive.error instanceof HttpError && waive.error.status === 403
            ? "Only a steward can waive a claim's late charge."
            : "Only an open or pending claim's late charge can be waived, and only once."}
        </p>
      )}
      {remind.isError && (
        <p role="alert" data-testid="claim-error">
          Only an open or pending claim can be reminded, and only once per sheet's today.
        </p>
      )}
      {defer.isError && (
        <p role="alert" data-testid="claim-error">
          Only an open claim whose due-by is outside any closed period can be deferred, and only to a date (yyyy-mm-dd) after
          the sheet's today.
        </p>
      )}
      {reassign.isError && (
        <p role="alert" data-testid="claim-error">
          {reassign.error instanceof HttpError && reassign.error.status === 403
            ? 'Your role may not move a claim to another person.'
            : reassign.error instanceof HttpError && reassign.error.status === 422
              ? 'The claim is dated after that person\'s retirement date.'
              : 'Only a draft, open or pending claim whose due-by is outside any closed period can be moved to another person.'}
        </p>
      )}
      {editRefused && !change.isError && (
        <p role="alert" data-testid="claim-error">
          {editRefusal}
        </p>
      )}
      {change.isError && lastAction === 'resettle' && (
        <p role="alert" data-testid="claim-error">
          Only a steward can re-settle a claim, and only a settled claim whose due-by is outside any closed period.
        </p>
      )}
      {change.isError && lastAction !== 'resettle' && change.error instanceof HttpError && change.error.status === 403 && (
        <p role="alert" data-testid="claim-error">
          Your role may not take that action on this claim (the sheet's settings say which roles may open,
          settle or void a claim); only a steward or the person's approver can approve or reject a pending claim, and whoever opened a
          claim cannot settle or approve it.
        </p>
      )}
      {change.isError && lastAction !== 'resettle' && change.error instanceof HttpError && change.error.status === 422 && (
        <p role="alert" data-testid="claim-error">
          {lastAction === 'open'
            ? "This claim's due is above the note threshold: give it a note before opening it."
            : "This claim's due is above the proof threshold: add a proof (one of each of the sheet's proof kinds, while set) before settling or approving it."}
        </p>
      )}
      {change.isError && lastAction === 'void' && change.error instanceof HttpError && change.error.status === 400 && (
        <p role="alert" data-testid="claim-error">
          Choose a reason from the sheet's list of void reasons before voiding the claim.
        </p>
      )}
      {change.isError && lastAction !== 'resettle' &&
        !(change.error instanceof HttpError && (change.error.status === 403 || change.error.status === 422)) &&
        !(lastAction === 'void' && change.error instanceof HttpError && change.error.status === 400) && (
        <p role="alert" data-testid="claim-error">
          {lastAction === 'settle' && settleOn.trim() !== '' &&
            'A claim can be settled as of a date (yyyy-mm-dd) on or before the sheet\'s today, and only one that existed by then. '}
          A {c.status} claim cannot be changed that way: a draft can be opened or voided, an open claim
          settled or voided, a pending claim approved, rejected (with a reason) or voided, a settled claim
          voided only by a steward within 7 days of its settlement, and a voided claim not at all; a draft
          can be deleted, and a deleted claim restored only on the day it was deleted; and no claim whose
          due-by is inside a closed period can be changed.
        </p>
      )}
      <ol data-testid="claim-log">
        {c.log.map((line, i) => (
          <li key={i} data-testid="claim-log-line">{line}</li>
        ))}
      </ol>
      <ClaimTimeline sheetId={sheetId} claimId={c.id} />
      <ol data-testid="claim-lines">
        {(c.lines ?? []).map((line, i) => (
          <li key={i} data-testid="claim-lines-line">{line}</li>
        ))}
      </ol>
      <input
        data-testid="claim-line-label"
        placeholder="line label"
        value={lineLabel}
        onChange={(e) => {
          setLineLabel(e.target.value);
          setEditRefused(false);
          change.reset();
          reassign.reset();
          defer.reset();
          remind.reset();
          waive.reset();
          hold.reset();
          comment.reset();
          proof.reset();
          split.reset();
          settlePart.reset();
          redate.reset();
          setDue.reset();
          assign.reset();
          inline.reset();
          addLine.reset();
          share.reset();
        }}
      />{' '}
      <input
        data-testid="claim-line-qty"
        placeholder="qty" inputMode="numeric"
        value={lineQty}
        onChange={(e) => {
          setLineQty(e.target.value);
          setEditRefused(false);
          change.reset();
          reassign.reset();
          defer.reset();
          remind.reset();
          waive.reset();
          hold.reset();
          comment.reset();
          proof.reset();
          split.reset();
          settlePart.reset();
          redate.reset();
          setDue.reset();
          assign.reset();
          inline.reset();
          addLine.reset();
          share.reset();
        }}
      />{' '}
      <input
        data-testid="claim-line-unit"
        placeholder="unit amount" inputMode="decimal"
        value={lineUnit}
        onChange={(e) => {
          setLineUnit(e.target.value);
          setEditRefused(false);
          change.reset();
          reassign.reset();
          defer.reset();
          remind.reset();
          waive.reset();
          hold.reset();
          comment.reset();
          proof.reset();
          split.reset();
          settlePart.reset();
          redate.reset();
          setDue.reset();
          assign.reset();
          inline.reset();
          addLine.reset();
          share.reset();
        }}
      />{' '}
      <button
        type="button"
        data-testid="claim-line-add"
        disabled={addLine.isPending}
        onClick={() => {
          setEditRefused(false);
          change.reset();
          reassign.reset();
          defer.reset();
          remind.reset();
          waive.reset();
          hold.reset();
          comment.reset();
          proof.reset();
          split.reset();
          settlePart.reset();
          redate.reset();
          setDue.reset();
          assign.reset();
          inline.reset();
          addLineOnce({ label: lineLabel, qty: lineQty, unit: lineUnit }, {
            onSuccess: () => {
              setLineLabel('');
              setLineQty('');
              setLineUnit('');
            },
          });
        }}
      >
        Add line
      </button>
      shared with{' '}
      <span data-testid="claim-shares">
        {(c.shares ?? [])
          .map((h) => `${everyone.find((p) => p.id === h.personId)?.name ?? ''} ${h.share}`)
          .join(', ')}
      </span>{' '}
      <select
        data-testid="claim-share-select"
        aria-label="Share with"
        value={shareWith}
        onChange={(e) => {
          setShareWith(e.target.value);
          resetForShare();
        }}
      >
        <option value="">share with…</option>
        {everyone.map((p) => (
          <option key={p.id} value={String(p.id)}>
            {p.name}
          </option>
        ))}
      </select>{' '}
      <input
        data-testid="claim-share-pct"
        placeholder="share %"
        value={sharePct}
        onChange={(e) => {
          setSharePct(e.target.value);
          resetForShare();
        }}
      />{' '}
      <button
        type="button"
        data-testid="claim-share-add"
        disabled={share.isPending}
        onClick={() => {
          resetForShare();
          shareOnce(
            { personId: shareWith === '' ? null : Number(shareWith), share: sharePct },
            {
              onSuccess: () => {
                setShareWith('');
                setSharePct('');
              },
            },
          );
        }}
      >
        Share
      </button>
      {share.isError && (
        <p role="alert" data-testid="claim-error">
          {share.error instanceof HttpError && share.error.status === 409
            ? "Only a claim that is not settled, void or deleted can be shared, not with its own person or someone already holding a share, and its shares cannot total more than 100.00."
            : share.error instanceof HttpError && share.error.status === 400
              ? 'Choose a person and enter a share with up to two decimals, more than 0.00.'
              : 'The share was refused: a viewer, an archived sheet or the as-of view cannot change anything.'}
        </p>
      )}
      <ol data-testid="claim-comments">
        {c.comments.map((line, i) => (
          <li key={i} data-testid="claim-comments-line">{line}</li>
        ))}
      </ol>
      <input
        data-testid="claim-comment-text"
        placeholder="comment"
        value={commentText}
        onChange={(e) => {
          setCommentText(e.target.value);
          setEditRefused(false);
          change.reset();
          reassign.reset();
          defer.reset();
          remind.reset();
          waive.reset();
          hold.reset();
          comment.reset();
          proof.reset();
          split.reset();
          settlePart.reset();
          redate.reset();
          setDue.reset();
          assign.reset();
          inline.reset();
          addLine.reset();
          share.reset();
        }}
      />{' '}
      <button
        type="button"
        data-testid="claim-comment-add"
        disabled={comment.isPending}
        onClick={() => {
          setEditRefused(false);
          change.reset();
          reassign.reset();
          defer.reset();
          remind.reset();
          waive.reset();
          hold.reset();
          proof.reset();
          split.reset();
          settlePart.reset();
          redate.reset();
          setDue.reset();
          assign.reset();
          inline.reset();
          addLine.reset();
          share.reset();
          commentOnce(commentText, { onSuccess: () => setCommentText('') });
        }}
      >
        Comment
      </button>
    </li>
  );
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
  const submitOnce = useSubmitOnce(save);
  const templates = useTemplates(sheetId).data ?? [];
  const fromTemplate = useClaimFromTemplate(sheetId, personId);
  const fromTemplateOnce = useSubmitOnce(fromTemplate);
  const [template, setTemplate] = useState('');
  // each claim's due: its amount at the rate for its person's grade in force on the claim's date,
  // n/a when none applies then; a settled claim's is the figure fixed when it was settled
  const person = (usePeople(sheetId).data ?? []).find((p) => p.id === personId);
  const dueOfClaim = useClaimDue(sheetId);
  const [editId, setEditId] = useState<number | null>(null);
  // whether the error shown is that of an edit the server refused as one the claim cannot take
  // (409): that editor is closed, the form back to adding, its error still shown until the form changes
  const [refusedEdit, setRefusedEdit] = useState(false);
  // moves on with each change or submit of the form, clearing a claim's refused-edit error
  const [formStamp, setFormStamp] = useState(0);
  const [amount, setAmount] = useState('');
  const [date, setDate] = useState('');
  const [note, setNote] = useState('');
  const [corrects, setCorrects] = useState('');
  const [ref, setRef] = useState('');
  const [tags, setTags] = useState('');
  const unlock = useUnlockClaim(sheetId);
  const me = useSession().data?.user ?? null;
  const restored = useRef(false);
  const editIdRef = useRef<number | null>(null);
  editIdRef.current = editId;

  const resetForm = () => {
    setEditId(null);
    setAmount('');
    setDate('');
    setNote('');
    setCorrects('');
    setRef('');
    setTags('');
  };

  const openEditor = (c: Claim) => {
    // opening another claim's editor cancels the one open before: its lock is released
    if (editId !== null && editId !== c.id) unlock.mutate(editId);
    save.reset();
    fromTemplate.reset();
    setEditId(c.id);
    setAmount(c.amount);
    setDate(c.date);
    setNote(c.note);
    setCorrects(c.corrects ?? '');
    setRef(c.ref ?? '');
    setTags((c.tags ?? []).join(', '));
  };

  // the editor is the lock: a claim this user's editor still locks (the sheet was re-loaded) opens
  // in the form again, so it can be saved or cancelled
  useEffect(() => {
    if (restored.current || !claims.data || me === null) return;
    restored.current = true;
    const held = mine.find((c) => c.lockedBy === me);
    if (held) openEditor(held);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [claims.data, me]);

  const submit = (e: FormEvent) => {
    e.preventDefault();
    fromTemplate.reset();
    setFormStamp((n) => n + 1);
    // an amount that is not a number with up to two decimals, 0.00 or more, or a date that is
    // not a date, is refused (400): the form keeps its values and shows its error
    setRefusedEdit(false);
    const id = editId;
    submitOnce(
      { id, input: { amount, date, note, corrects, ref, tags } },
      {
        onSuccess: resetForm,
        onError: (error) => {
          // an edit the claim cannot take (409) closes the editor, releasing its lock; any other
          // refused save leaves it open
          if (id === null || !(error instanceof HttpError && error.status === 409)) return;
          if (editIdRef.current !== id) return;
          unlock.mutate(id);
          resetForm();
          setRefusedEdit(true);
        },
      },
    );
  };

  const field = (set: (v: string) => void) => (e: { target: { value: string } }) => {
    set(e.target.value);
    save.reset();
    setRefusedEdit(false);
    fromTemplate.reset();
    setFormStamp((n) => n + 1);
  };

  // a claim from a template: a DRAFT of its amount and note now, under every rule of the form
  const addFromTemplate = () => {
    save.reset();
    fromTemplateOnce(template);
  };

  return (
    <td data-testid="person-claims">
      <ul data-testid="claim-list">
        {mine.map((c) => (
          <ClaimRow
            key={c.id}
            sheetId={sheetId}
            claim={c}
            due={((d) => (d === null ? 'n/a' : money(d)))(dueOfClaim(c, gradeOn(person, c.date)))}
            editing={editId === c.id}
            onEdit={() => openEditor(c)}
            onCancel={() => {
              save.reset();
              fromTemplate.reset();
              unlock.mutate(c.id);
              resetForm();
            }}
            formStamp={formStamp}
            onEditRefused={() => {
              if (editIdRef.current === c.id) resetForm();
            }}
          />
        ))}
      </ul>
      <form data-testid="claim-form" onSubmit={submit}>
        <input data-testid="claim-form-amount" placeholder="0.00" value={amount} onChange={field(setAmount)} />{' '}
        <input data-testid="claim-form-date" placeholder="yyyy-mm-dd" value={date} onChange={field(setDate)} />{' '}
        <input data-testid="claim-form-note" placeholder="note" value={note} onChange={field(setNote)} />{' '}
        <input data-testid="claim-form-corrects" placeholder="corrects #" value={corrects} onChange={field(setCorrects)} />{' '}
        <input data-testid="claim-form-ref" placeholder="reference" value={ref} onChange={field(setRef)} />{' '}
        <input data-testid="claim-form-tags" placeholder="tags, comma separated" value={tags} onChange={field(setTags)} />{' '}
        <button type="submit" data-testid="claim-form-submit" disabled={save.isPending}>
          {editId === null ? 'Add claim' : 'Save claim'}
        </button>{' '}
        <select
          data-testid="claim-template-select"
          value={template}
          onChange={(e) => {
            setTemplate(e.target.value);
            fromTemplate.reset();
          }}
        >
          <option value="">(template)</option>
          {templates.map((t) => (
            <option key={t.name} value={t.name}>
              {t.name}
            </option>
          ))}
        </select>{' '}
        <button type="button" data-testid="claim-template-add" disabled={fromTemplate.isPending} onClick={addFromTemplate}>
          Add from template
        </button>
        {fromTemplate.isError && !save.isError && (
          <p role="alert" data-testid="claim-form-error">
            {fromTemplate.error instanceof HttpError && fromTemplate.error.status === 422
              ? "The claim is dated after the person's retirement date."
              : fromTemplate.error instanceof HttpError && fromTemplate.error.status === 404
                ? 'Choose a template.'
                : "The template's claim was refused: its date's due-by (the date plus its terms) must be outside any closed period."}
          </p>
        )}
        {save.isError && save.error instanceof HttpError && save.error.status === 409 && (editId !== null || refusedEdit) && (
          <p role="alert" data-testid="claim-form-error">
            Only a draft claim whose due-by is outside any closed period can be edited: to change an open claim, void it and
            add a new one.
          </p>
        )}
        {save.isError && save.error instanceof HttpError && save.error.status === 423 && editId !== null && (
          <p role="alert" data-testid="claim-form-error">
            Another user is editing this claim: it is locked until they save or cancel.
          </p>
        )}
        {save.isError && save.error instanceof HttpError && save.error.status === 422 && (
          <p role="alert" data-testid="claim-form-error">
            The claim is dated after the person's retirement date.
          </p>
        )}
        {save.isError &&
          !(save.error instanceof HttpError && save.error.status === 422) &&
          !(save.error instanceof HttpError && save.error.status === 423 && editId !== null) &&
          !(save.error instanceof HttpError && save.error.status === 409 && (editId !== null || refusedEdit)) && (
          <p role="alert" data-testid="claim-form-error">
            Enter an amount with up to two decimals (a negative one only as a correction naming, by number, a settled claim of this person), and a date as yyyy-mm-dd whose due-by (the date plus its terms) is outside any closed
            period.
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
