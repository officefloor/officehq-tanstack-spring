import { Col } from '../people/columns';
import { useEffect, useRef, useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useSubmitOnce } from '../../query/submitOnce';
import { PersonColumnHeads, PersonColumns, PersonDetail } from '../../slots/defs/personColumns';
import { postJson, putJson } from '../../api/http';
import { useCurrentSheet, useCurrentUser } from '../session/session';
import type { Person } from '../people/people';
import { claimsKey, retiredIds, isReviewLate, isPendingLate, sumAmounts, tagsOf, useClaims } from './claims';
import type { Claim } from './claims';
import { claimDue, useRates } from '../rates/rates';
import { claimPeriodDate, periodOf, usePeriods } from '../periods/periods';
import { graceOn, policyVersionOn, useSheetFloor, useSheetInfo, useSheetLate, useSheetTerms, useSheetToday } from '../sheet/sheet';
import { dueBy, isOverdue } from '../overdue/overdue';
import { gradeOn, usePeople } from '../people/people';
import { useSelectedClaims } from './selection';
import { useVoidReasons } from '../voidReasons/voidReasons';
import { useTemplates } from '../templates/templates';
import { useFig } from '../locale/locale';
import { ClaimTimeline } from './claimTimeline';

// A person's claims: their claimed total as a column on the row, and under the row the list of
// their claims (newest first) with one form that adds a claim or, once a claim's editor is
// opened, saves that claim.

function ClaimedHead() {
  return <th>Claimed</th>;
}

function Claimed({ person }: { person: Person }) {
  const fig = useFig();
  const claims = useClaims();
  const mine = (claims.data ?? []).filter((c) => c.personId === person.id);
  return <Col k="claimed"><td data-testid="person-claimed">{fig(sumAmounts(mine, retiredIds([person])))}</td></Col>;
}

type Form = { amount: string; date: string; note: string; corrects: string; ref: string; tags: string };
const EMPTY: Form = { amount: '', date: '', note: '', corrects: '', ref: '', tags: '' };

type StatusAction = 'open' | 'review' | 'settle' | 'void' | 'approve' | 'reject' | 'resettle' | 'delete' | 'restore';

// A claim's action buttons: its status buttons and its Edit. Every status button is offered; one the
// claim's status does not allow is refused by the server and shows the claim's error. Only a DRAFT
// whose due-by is outside a closed period can be edited: Edit on any other claim is refused with the claim's error and
// opens no editor (to change an open claim, void it and add a new one). Edit locks the claim on the
// server for other users until its editor is saved or cancelled (or the sheet's today changes); Edit on
// a claim another user holds open, or by a viewer, is refused the same way. The error goes with the
// next action on the claim.
function ClaimActions({
  claim,
  editing,
  onEdit,
  onEditRefused,
  onCancel,
  formSubmits,
}: {
  claim: Claim;
  editing: boolean;
  onEdit: () => void;
  onEditRefused: () => void;
  onCancel: () => void;
  /** How many times the person's claim form has been submitted: a submit takes away a refused edit's error. */
  formSubmits: number;
}) {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const queryClient = useQueryClient();
  const periods = usePeriods();
  const [editRefused, setEditRefused] = useState(false);
  useEffect(() => {
    setEditRefused(false);
  }, [formSubmits]);
  const [reason, setReason] = useState('');
  // the reason a void is made with, chosen from the sheet's list (needed while the list is not empty)
  const voidReasons = useVoidReasons();
  const [voidReason, setVoidReason] = useState('');
  // settle as of a date (blank: now): the frozen figure is the claim's due as it stood at the end of that day
  const [settleOn, setSettleOn] = useState('');
  const act = useMutation({
    mutationFn: (action: StatusAction) =>
      postJson<Claim>(
        `/api/sheets/${encodeURIComponent(sheet)}/claims/${claim.id}/${action}`,
        action === 'reject'
          ? { by: user, reason: reason.trim() }
          : action === 'void'
            ? { by: user, reason: voidReason }
            : action === 'settle' && settleOn.trim()
              ? { by: user, on: settleOn.trim() }
              : { by: user },
      ),
    onSuccess: (_data, action) => {
      if (action === 'reject') setReason('');
      if (action === 'void') setVoidReason('');
      if (action === 'settle') setSettleOn('');
    },
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheet) });
    },
  });
  const submitAct = useSubmitOnce(act);
  const people = usePeople();
  const [moveTo, setMoveTo] = useState('');
  const move = useMutation({
    mutationFn: (personId: number) =>
      postJson<Claim>(`/api/sheets/${encodeURIComponent(sheet)}/claims/${claim.id}/reassign`, {
        by: user,
        personId,
      }),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheet) });
    },
  });
  const submitMove = useSubmitOnce(move);
  const [deferUntil, setDeferUntil] = useState('');
  const defer = useMutation({
    mutationFn: (until: string) =>
      postJson<Claim>(`/api/sheets/${encodeURIComponent(sheet)}/claims/${claim.id}/defer`, { by: user, until }),
    onSuccess: () => setDeferUntil(''),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheet) });
    },
  });
  const submitDefer = useSubmitOnce(defer);
  // raise the claim's proofs count by one, a proof of the kind chosen (none chosen: a receipt; refused for a
  // settled or void claim, or one whose due-by is in a closed period)
  const [proofKind, setProofKind] = useState('');
  const proof = useMutation({
    mutationFn: (kind: string) =>
      postJson<Claim>(`/api/sheets/${encodeURIComponent(sheet)}/claims/${claim.id}/proof`, kind ? { by: user, kind } : { by: user }),
    onSuccess: () => setProofKind(''),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheet) });
    },
  });
  const submitProof = useSubmitOnce(proof);
  // remind an OPEN or PENDING claim, once per sheet-today
  const remind = useMutation({
    mutationFn: () => postJson<Claim>(`/api/sheets/${encodeURIComponent(sheet)}/claims/${claim.id}/remind`, { by: user }),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheet) });
    },
  });
  const submitRemind = useSubmitOnce(remind);
  // waive an OPEN or PENDING claim's late charge (a steward), once
  const waive = useMutation({
    mutationFn: () => postJson<Claim>(`/api/sheets/${encodeURIComponent(sheet)}/claims/${claim.id}/waive`, { by: user }),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheet) });
    },
  });
  const submitWaive = useSubmitOnce(waive);
  // hold an OPEN or PENDING claim, or release it when held (a toggle)
  const holdToggle = useMutation({
    mutationFn: () => postJson<Claim>(`/api/sheets/${encodeURIComponent(sheet)}/claims/${claim.id}/hold`, { by: user }),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheet) });
    },
  });
  const submitHold = useSubmitOnce(holdToggle);
  // assign a REVIEW claim's review to a user (a steward; a blank user is refused)
  const [reviewUser, setReviewUser] = useState('');
  const assignReview = useMutation({
    mutationFn: (assignee: string) =>
      postJson<Claim>(`/api/sheets/${encodeURIComponent(sheet)}/claims/${claim.id}/assign-review`, { by: user, user: assignee }),
    onSuccess: () => setReviewUser(''),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheet) });
    },
  });
  const submitAssignReview = useSubmitOnce(assignReview);
  // share the claim with another person on the sheet at a percent (two decimals, above 0.00)
  const [shareWith, setShareWith] = useState('');
  const [sharePct, setSharePct] = useState('');
  const shareAdd = useMutation({
    mutationFn: (v: { personId: number; share: string }) =>
      postJson<Claim>(`/api/sheets/${encodeURIComponent(sheet)}/claims/${claim.id}/share`, { by: user, ...v }),
    onSuccess: () => {
      setShareWith('');
      setSharePct('');
    },
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheet) });
    },
  });
  const submitShare = useSubmitOnce(shareAdd);
  // comment the claim: kept with who wrote it and the sheet's today (an empty comment is refused)
  const [commentText, setCommentText] = useState('');
  const comment = useMutation({
    mutationFn: (text: string) =>
      postJson<Claim>(`/api/sheets/${encodeURIComponent(sheet)}/claims/${claim.id}/comments`, { by: user, text }),
    onSuccess: () => setCommentText(''),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheet) });
    },
  });
  const submitComment = useSubmitOnce(comment);
  // split an amount off an OPEN claim into a new OPEN claim (listed newest under the person)
  const [splitAmount, setSplitAmount] = useState('');
  const split = useMutation({
    mutationFn: (amount: string) =>
      postJson<Claim>(`/api/sheets/${encodeURIComponent(sheet)}/claims/${claim.id}/split`, { by: user, amount }),
    onSuccess: () => setSplitAmount(''),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheet) });
    },
  });
  const submitSplit = useSubmitOnce(split);
  // part-settle an OPEN claim: split the amount off it and settle the new claim at once (one action)
  const [partAmount, setPartAmount] = useState('');
  const partSettle = useMutation({
    mutationFn: (amount: string) =>
      postJson<Claim>(`/api/sheets/${encodeURIComponent(sheet)}/claims/${claim.id}/settle-part`, { by: user, amount }),
    onSuccess: () => setPartAmount(''),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheet) });
    },
  });
  const submitPartSettle = useSubmitOnce(partSettle);
  // re-date an OPEN or PENDING claim (a steward)
  const [newDate, setNewDate] = useState('');
  const redate = useMutation({
    mutationFn: (date: string) =>
      postJson<Claim>(`/api/sheets/${encodeURIComponent(sheet)}/claims/${claim.id}/redate`, { by: user, date }),
    onSuccess: () => setNewDate(''),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheet) });
    },
  });
  const submitRedate = useSubmitOnce(redate);
  // set a DRAFT, OPEN or PENDING claim's due-by directly (a steward): it stays as set
  const [newDueBy, setNewDueBy] = useState('');
  const setDueBy = useMutation({
    mutationFn: (date: string) =>
      postJson<Claim>(`/api/sheets/${encodeURIComponent(sheet)}/claims/${claim.id}/due-by`, { by: user, date }),
    onSuccess: () => setNewDueBy(''),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheet) });
    },
  });
  const submitDueBy = useSubmitOnce(setDueBy);
  // change a DRAFT's amount in the row: saved through the claim editor's endpoint (same rules, same
  // CLAIM_EDITED record), keeping the claim's date, note and corrects as they are
  const [inlineAmount, setInlineAmount] = useState('');
  const inline = useMutation({
    mutationFn: (amount: string) =>
      putJson<Claim>(`/api/sheets/${encodeURIComponent(sheet)}/claims/${claim.id}`, {
        amount,
        date: claim.date,
        note: claim.note,
        corrects: claim.corrects ?? '',
        ref: claim.ref ?? '',
        tags: claim.tags ?? '',
        by: user,
      }),
    onSuccess: () => setInlineAmount(''),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheet) });
    },
  });
  const submitInline = useSubmitOnce(inline);
  // add a line to a DRAFT claim: its amount becomes its lines' total (counts as editing the claim)
  const [lineLabel, setLineLabel] = useState('');
  const [lineQty, setLineQty] = useState('');
  const [lineUnit, setLineUnit] = useState('');
  const lineAdd = useMutation({
    mutationFn: (f: { label: string; qty: string; unit: string }) =>
      postJson<Claim>(`/api/sheets/${encodeURIComponent(sheet)}/claims/${claim.id}/lines`, { by: user, ...f }),
    onSuccess: () => {
      setLineLabel('');
      setLineQty('');
      setLineUnit('');
    },
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheet) });
    },
  });
  const submitLine = useSubmitOnce(lineAdd);
  // open the claim's editor: the server locks the claim for this user, or refuses
  const lock = useMutation({
    mutationFn: () => postJson<Claim>(`/api/sheets/${encodeURIComponent(sheet)}/claims/${claim.id}/lock`, { by: user }),
    onError: () => {
      setEditRefused(true);
      onEditRefused();
    },
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheet) });
    },
  });
  const submitLock = useSubmitOnce(lock);
  const redateClaim = () => {
    setEditRefused(false);
    act.reset();
    move.reset();
    defer.reset();
    proof.reset();
    remind.reset();
    waive.reset();
    holdToggle.reset();
    comment.reset();
    split.reset();
    partSettle.reset();
    redate.reset();
    setDueBy.reset();
    inline.reset();
    lineAdd.reset();
    shareAdd.reset();
    assignReview.reset();
    submitRedate(newDate.trim());
  };
  const setDueByClaim = () => {
    setEditRefused(false);
    act.reset();
    move.reset();
    defer.reset();
    proof.reset();
    remind.reset();
    waive.reset();
    holdToggle.reset();
    comment.reset();
    split.reset();
    partSettle.reset();
    redate.reset();
    setDueBy.reset();
    inline.reset();
    lineAdd.reset();
    shareAdd.reset();
    assignReview.reset();
    submitDueBy(newDueBy.trim());
  };
  const splitClaim = () => {
    setEditRefused(false);
    act.reset();
    move.reset();
    defer.reset();
    proof.reset();
    remind.reset();
    waive.reset();
    holdToggle.reset();
    comment.reset();
    split.reset();
    partSettle.reset();
    redate.reset();
    setDueBy.reset();
    inline.reset();
    lineAdd.reset();
    shareAdd.reset();
    assignReview.reset();
    submitSplit(splitAmount.trim());
  };
  const partSettleClaim = () => {
    setEditRefused(false);
    act.reset();
    move.reset();
    defer.reset();
    proof.reset();
    remind.reset();
    waive.reset();
    holdToggle.reset();
    comment.reset();
    split.reset();
    partSettle.reset();
    redate.reset();
    setDueBy.reset();
    inline.reset();
    lineAdd.reset();
    shareAdd.reset();
    assignReview.reset();
    submitPartSettle(partAmount.trim());
  };
  const addProof = () => {
    setEditRefused(false);
    act.reset();
    move.reset();
    defer.reset();
    proof.reset();
    remind.reset();
    waive.reset();
    holdToggle.reset();
    comment.reset();
    split.reset();
    partSettle.reset();
    redate.reset();
    setDueBy.reset();
    inline.reset();
    lineAdd.reset();
    shareAdd.reset();
    assignReview.reset();
    submitProof(proofKind);
  };
  const commentClaim = () => {
    setEditRefused(false);
    act.reset();
    move.reset();
    defer.reset();
    proof.reset();
    remind.reset();
    waive.reset();
    holdToggle.reset();
    comment.reset();
    split.reset();
    partSettle.reset();
    redate.reset();
    setDueBy.reset();
    inline.reset();
    lineAdd.reset();
    shareAdd.reset();
    assignReview.reset();
    submitComment(commentText);
  };
  const remindClaim = () => {
    setEditRefused(false);
    act.reset();
    move.reset();
    defer.reset();
    proof.reset();
    remind.reset();
    waive.reset();
    holdToggle.reset();
    comment.reset();
    split.reset();
    partSettle.reset();
    redate.reset();
    setDueBy.reset();
    inline.reset();
    lineAdd.reset();
    shareAdd.reset();
    assignReview.reset();
    submitRemind(undefined);
  };
  const waiveClaim = () => {
    setEditRefused(false);
    act.reset();
    move.reset();
    defer.reset();
    proof.reset();
    remind.reset();
    waive.reset();
    holdToggle.reset();
    comment.reset();
    split.reset();
    partSettle.reset();
    redate.reset();
    setDueBy.reset();
    inline.reset();
    lineAdd.reset();
    shareAdd.reset();
    assignReview.reset();
    submitWaive(undefined);
  };
  const assignReviewClaim = () => {
    setEditRefused(false);
    act.reset();
    move.reset();
    defer.reset();
    proof.reset();
    remind.reset();
    waive.reset();
    holdToggle.reset();
    comment.reset();
    split.reset();
    partSettle.reset();
    redate.reset();
    setDueBy.reset();
    inline.reset();
    lineAdd.reset();
    shareAdd.reset();
    submitAssignReview(reviewUser);
  };
  const holdClaim = () => {
    setEditRefused(false);
    act.reset();
    move.reset();
    defer.reset();
    proof.reset();
    remind.reset();
    waive.reset();
    holdToggle.reset();
    comment.reset();
    split.reset();
    partSettle.reset();
    redate.reset();
    setDueBy.reset();
    inline.reset();
    lineAdd.reset();
    shareAdd.reset();
    assignReview.reset();
    submitHold(undefined);
  };
  const shareClaim = () => {
    setEditRefused(false);
    act.reset();
    move.reset();
    defer.reset();
    proof.reset();
    remind.reset();
    waive.reset();
    holdToggle.reset();
    comment.reset();
    split.reset();
    partSettle.reset();
    redate.reset();
    setDueBy.reset();
    inline.reset();
    lineAdd.reset();
    shareAdd.reset();
    assignReview.reset();
    const target = Number(shareWith);
    submitShare({ personId: shareWith === '' || Number.isNaN(target) ? -1 : target, share: sharePct.trim() });
  };
  const deferClaim = () => {
    setEditRefused(false);
    act.reset();
    move.reset();
    defer.reset();
    proof.reset();
    remind.reset();
    waive.reset();
    holdToggle.reset();
    comment.reset();
    split.reset();
    partSettle.reset();
    redate.reset();
    setDueBy.reset();
    inline.reset();
    lineAdd.reset();
    shareAdd.reset();
    assignReview.reset();
    submitDefer(deferUntil.trim());
  };
  const run = (action: StatusAction) => {
    setEditRefused(false);
    move.reset();
    defer.reset();
    proof.reset();
    remind.reset();
    waive.reset();
    holdToggle.reset();
    comment.reset();
    split.reset();
    partSettle.reset();
    redate.reset();
    setDueBy.reset();
    inline.reset();
    lineAdd.reset();
    shareAdd.reset();
    assignReview.reset();
    submitAct(action);
  };
  const reassign = () => {
    setEditRefused(false);
    act.reset();
    move.reset();
    defer.reset();
    proof.reset();
    remind.reset();
    waive.reset();
    holdToggle.reset();
    comment.reset();
    split.reset();
    partSettle.reset();
    redate.reset();
    setDueBy.reset();
    inline.reset();
    lineAdd.reset();
    shareAdd.reset();
    assignReview.reset();
    const target = Number(moveTo);
    submitMove(moveTo === '' || Number.isNaN(target) ? -1 : target);
  };
  const addLine = () => {
    setEditRefused(false);
    act.reset();
    move.reset();
    defer.reset();
    proof.reset();
    remind.reset();
    waive.reset();
    holdToggle.reset();
    comment.reset();
    split.reset();
    partSettle.reset();
    redate.reset();
    setDueBy.reset();
    inline.reset();
    lineAdd.reset();
    shareAdd.reset();
    assignReview.reset();
    submitLine({ label: lineLabel.trim(), qty: lineQty.trim(), unit: lineUnit.trim() });
  };
  const saveInline = () => {
    setEditRefused(false);
    act.reset();
    move.reset();
    defer.reset();
    proof.reset();
    remind.reset();
    waive.reset();
    holdToggle.reset();
    comment.reset();
    split.reset();
    partSettle.reset();
    redate.reset();
    setDueBy.reset();
    inline.reset();
    lineAdd.reset();
    shareAdd.reset();
    assignReview.reset();
    submitInline(inlineAmount.trim());
  };
  const edit = () => {
    act.reset();
    move.reset();
    defer.reset();
    proof.reset();
    remind.reset();
    waive.reset();
    holdToggle.reset();
    comment.reset();
    split.reset();
    partSettle.reset();
    redate.reset();
    setDueBy.reset();
    inline.reset();
    lineAdd.reset();
    shareAdd.reset();
    assignReview.reset();
    setEditRefused(false);
    // refused at once when the sheet as loaded already shows it cannot be edited (not a DRAFT, or its
    // due-by in a closed period) or is held by another user
    const period = periodOf(periods.data ?? [], claimPeriodDate(claim));
    if (claim.status !== 'DRAFT' || (period?.closed && !period.soft) || (claim.lockedBy != null && claim.lockedBy !== user)) {
      setEditRefused(true);
      return;
    }
    // the editor opens at once; it closes again if the server refuses the lock
    onEdit();
    submitLock(undefined);
  };
  return (
    <>
      <button type="button" data-testid="claim-open" disabled={act.isPending} onClick={() => run('open')}>
        Open
      </button>
      <button type="button" data-testid="claim-review" disabled={act.isPending} onClick={() => run('review')}>
        Review
      </button>
      <input
        data-testid="claim-review-user"
        placeholder="Assign review to"
        value={reviewUser}
        onChange={(e) => {
          setReviewUser(e.target.value);
          assignReview.reset();
        }}
      />
      <button type="button" data-testid="claim-review-assign" disabled={assignReview.isPending} onClick={assignReviewClaim}>
        Assign review
      </button>
      <input
        data-testid="claim-settle-date"
        placeholder="Settle as of (yyyy-mm-dd)"
        value={settleOn}
        onChange={(e) => {
          setSettleOn(e.target.value);
          act.reset();
        }}
      />
      <button type="button" data-testid="claim-settle" disabled={act.isPending} onClick={() => run('settle')}>
        Settle
      </button>
      <select
        data-testid="claim-void-reason"
        value={voidReason}
        onChange={(e) => {
          setVoidReason(e.target.value);
          act.reset();
        }}
      >
        <option value="">Void reason</option>
        {(voidReasons.data ?? []).map((r) => (
          <option key={r.id} value={r.reason}>
            {r.reason}
          </option>
        ))}
      </select>
      <button type="button" data-testid="claim-void" disabled={act.isPending} onClick={() => run('void')}>
        Void
      </button>
      <button type="button" data-testid="claim-approve" disabled={act.isPending} onClick={() => run('approve')}>
        Approve
      </button>
      <input
        data-testid="claim-reject-reason"
        placeholder="Reason"
        value={reason}
        onChange={(e) => {
          setReason(e.target.value);
          act.reset();
        }}
      />
      <button type="button" data-testid="claim-reject" disabled={act.isPending} onClick={() => run('reject')}>
        Reject
      </button>
      <button type="button" data-testid="claim-resettle" disabled={act.isPending} onClick={() => run('resettle')}>
        Re-settle
      </button>
      <button type="button" data-testid="claim-delete" disabled={act.isPending} onClick={() => run('delete')}>
        Delete
      </button>
      <button type="button" data-testid="claim-restore" disabled={act.isPending} onClick={() => run('restore')}>
        Restore
      </button>
      <button type="button" data-testid="claim-edit" disabled={lock.isPending} onClick={edit}>
        Edit
      </button>
      <input
        data-testid="claim-inline-amount"
        placeholder="New amount"
        inputMode="decimal"
        value={inlineAmount}
        onChange={(e) => {
          setInlineAmount(e.target.value);
          inline.reset();
    lineAdd.reset();
    shareAdd.reset();
    assignReview.reset();
        }}
      />
      <button type="button" data-testid="claim-inline-save" disabled={inline.isPending} onClick={saveInline}>
        Save amount
      </button>
      {editing && (
        <button type="button" data-testid="claim-cancel" onClick={onCancel}>
          Cancel
        </button>
      )}
      <select
        data-testid="claim-reassign-to"
        value={moveTo}
        onChange={(e) => {
          setMoveTo(e.target.value);
          move.reset();
        }}
      >
        <option value="">Move to…</option>
        {(people.data ?? []).map((p) => (
          <option key={p.id} value={String(p.id)}>
            {p.name}
          </option>
        ))}
      </select>
      <button type="button" data-testid="claim-reassign" disabled={move.isPending} onClick={reassign}>
        Reassign
      </button>
      <input
        data-testid="claim-defer-date"
        placeholder="Defer until yyyy-mm-dd"
        value={deferUntil}
        onChange={(e) => {
          setDeferUntil(e.target.value);
          defer.reset();
        }}
      />
      <button type="button" data-testid="claim-defer" disabled={defer.isPending} onClick={deferClaim}>
        Defer
      </button>
      <select
        data-testid="claim-proof-kind"
        value={proofKind}
        onChange={(e) => {
          setProofKind(e.target.value);
          proof.reset();
        }}
      >
        <option value="">Proof kind (receipt)</option>
        <option value="receipt">receipt</option>
        <option value="photo">photo</option>
      </select>
      <button type="button" data-testid="claim-proof" disabled={proof.isPending} onClick={addProof}>
        Add proof
      </button>
      <button type="button" data-testid="claim-remind" disabled={remind.isPending} onClick={remindClaim}>
        Remind
      </button>
      <button type="button" data-testid="claim-waive" disabled={waive.isPending} onClick={waiveClaim}>
        Waive late charge
      </button>
      <button type="button" data-testid="claim-hold" disabled={holdToggle.isPending} onClick={holdClaim}>
        {claim.held ? 'Release' : 'Hold'}
      </button>
      <select
        data-testid="claim-share-select"
        value={shareWith}
        onChange={(e) => {
          setShareWith(e.target.value);
          shareAdd.reset();
        }}
      >
        <option value="">Share with…</option>
        {(people.data ?? []).map((p) => (
          <option key={p.id} value={String(p.id)}>
            {p.name}
          </option>
        ))}
      </select>
      <input
        data-testid="claim-share-pct"
        placeholder="Share %"
        inputMode="decimal"
        value={sharePct}
        onChange={(e) => {
          setSharePct(e.target.value);
          shareAdd.reset();
        }}
      />
      <button type="button" data-testid="claim-share-add" disabled={shareAdd.isPending} onClick={shareClaim}>
        Share
      </button>
      <input
        data-testid="claim-comment-text"
        placeholder="Comment"
        value={commentText}
        onChange={(e) => {
          setCommentText(e.target.value);
          comment.reset();
        }}
      />
      <button type="button" data-testid="claim-comment-add" disabled={comment.isPending} onClick={commentClaim}>
        Comment
      </button>
      <input
        data-testid="claim-line-label"
        placeholder="Line label"
        value={lineLabel}
        onChange={(e) => {
          setLineLabel(e.target.value);
          lineAdd.reset();
        }}
      />
      <input
        data-testid="claim-line-qty"
        placeholder="Qty"
        inputMode="numeric"
        value={lineQty}
        onChange={(e) => {
          setLineQty(e.target.value);
          lineAdd.reset();
        }}
      />
      <input
        data-testid="claim-line-unit"
        placeholder="Unit amount"
        inputMode="decimal"
        value={lineUnit}
        onChange={(e) => {
          setLineUnit(e.target.value);
          lineAdd.reset();
        }}
      />
      <button type="button" data-testid="claim-line-add" disabled={lineAdd.isPending} onClick={addLine}>
        Add line
      </button>
      <input
        data-testid="claim-split-amount"
        placeholder="Split off amount"
        inputMode="decimal"
        value={splitAmount}
        onChange={(e) => {
          setSplitAmount(e.target.value);
          split.reset();
          partSettle.reset();
        }}
      />
      <button type="button" data-testid="claim-split" disabled={split.isPending} onClick={splitClaim}>
        Split
      </button>
      <input
        data-testid="claim-settle-part-amount"
        placeholder="Settle part amount"
        inputMode="decimal"
        value={partAmount}
        onChange={(e) => {
          setPartAmount(e.target.value);
          partSettle.reset();
        }}
      />
      <button type="button" data-testid="claim-settle-part" disabled={partSettle.isPending} onClick={partSettleClaim}>
        Settle part
      </button>
      <input
        data-testid="claim-date-new"
        placeholder="New date yyyy-mm-dd"
        value={newDate}
        onChange={(e) => {
          setNewDate(e.target.value);
          redate.reset();
        }}
      />
      <button type="button" data-testid="claim-redate" disabled={redate.isPending} onClick={redateClaim}>
        Re-date
      </button>
      <input
        data-testid="claim-due-by-new"
        placeholder="New due-by yyyy-mm-dd"
        value={newDueBy}
        onChange={(e) => {
          setNewDueBy(e.target.value);
          setDueBy.reset();
        }}
      />
      <button type="button" data-testid="claim-set-due-by" disabled={setDueBy.isPending} onClick={setDueByClaim}>
        Set due-by
      </button>
      {inline.isError && (
        <span data-testid="claim-error">
          Enter an amount (up to two decimals; a negative amount is a correction and must give the number of a settled claim of this person it corrects); only a draft claim whose due-by is outside any closed period can be edited, not by a viewer, and not while another user has its editor open.
        </span>
      )}
      {lineAdd.isError && (
        <span data-testid="claim-error">
          A line needs a label, a quantity (a whole number, at least 1) and a unit amount (up to two decimals); only a draft claim whose due-by is outside any closed period takes lines, not by a viewer, and not while another user has its editor open.
        </span>
      )}
      {redate.isError && (
        <span data-testid="claim-error">
          Only a steward can re-date a claim, and only an open or pending one, to a date (yyyy-mm-dd) not after its person retired; a claim whose due-by is in a closed period cannot be re-dated.
        </span>
      )}
      {setDueBy.isError && (
        <span data-testid="claim-error">
          Only a steward can set a claim's due-by, and only a draft, open or pending one's, to a date (yyyy-mm-dd); neither its due-by now nor the new one may be in a closed period.
        </span>
      )}
      {split.isError && (
        <span data-testid="claim-error">
          Only an open claim (not pending, deferred, settled, nor one whose due-by is in a closed period) can be split, by a role that may open a claim, and the amount split off must be more than 0.00 and less than the claim's amount.
        </span>
      )}
      {partSettle.isError && (
        <span data-testid="claim-error">
          A part is settled only from an open claim, split off it as a split allows and settled as a settle allows: not by who opened or last edited the claim, and not while the claim's due is above the proof threshold and it lacks a proof.
        </span>
      )}
      {proof.isError && (
        <span data-testid="claim-error">
          A settled or void claim takes no more proofs, nor does a claim whose due-by is in a closed period.
        </span>
      )}
      {comment.isError && (
        <span data-testid="claim-error">
          A comment cannot be empty, and cannot be added by a viewer, on an archived sheet or while the sheet is shown as of a date.
        </span>
      )}
      {remind.isError && (
        <span data-testid="claim-error">
          Only an open or pending claim can be reminded, and only once a day (the sheet's today), not by a viewer.
        </span>
      )}
      {waive.isError && (
        <span data-testid="claim-error">
          Only a steward can waive a late charge, only on an open or pending claim, and only once.
        </span>
      )}
      {shareAdd.isError && (
        <span data-testid="claim-error">
          A claim is shared with another person on the sheet (not its own person, nor one already holding a share of it) at a percent above 0.00 with up to two decimals, the shares totalling at most 100.00; a settled, void or deleted claim cannot be shared.
        </span>
      )}
      {assignReview.isError && (
        <span data-testid="claim-error">
          Only a steward can assign a claim's review, only while it is in review, and only to a user (not blank).
        </span>
      )}
      {holdToggle.isError && (
        <span data-testid="claim-error">
          Only an open or pending claim can be held or released, and not by a viewer.
        </span>
      )}
      {defer.isError && (
        <span data-testid="claim-error">
          Only an open claim can be deferred, to a date (yyyy-mm-dd) after the sheet's today, and not a claim whose due-by is in a closed period.
        </span>
      )}
      {move.isError && (
        <span data-testid="claim-error">
          Only a role the permission matrix allows (by default a steward) can move a claim, and only a draft, open or pending one, to another person on the sheet (not one whose due-by is in a closed period, nor dated after that person retired).
        </span>
      )}
      {editRefused && (
        <span data-testid="claim-error">
          Only a draft claim whose due-by is outside any closed period can be edited (to change an open claim, void it and add a new one), not by a viewer, and not while another user has its editor open.
        </span>
      )}
      {act.isError && (
        <span data-testid="claim-error">
          A draft claim can be opened or voided, an open claim settled (by someone other than who opened it; a clerk settling one whose due is above the clerk limit makes it pending) or voided; a pending claim approved (by a steward, or the person's approver, other than who opened or last edited it), rejected with a reason, or voided; a settled claim can only be re-settled by a steward, or voided by a steward within 7 days of its settlement; a draft claim can be deleted, and a deleted claim restored to a draft only on the sheet's today it was deleted; a void or deleted claim cannot otherwise change, nor can a claim whose due-by is in a closed period. Opening, settling and voiding are open to the roles the permission matrix allows. While the sheet has void reasons, a claim is voided only with a reason chosen from them. A claim whose due is above the proof threshold cannot be settled or approved until it has a proof. A claim whose due is above the note threshold cannot be opened while its note is empty. A claim whose due is above the review threshold goes to review when opened: only a steward can review it, which opens it; while in review it cannot be edited, settled or split, but it can be voided. A claim settled as of a date is settled at its due as it stood at the end of that date: the date (yyyy-mm-dd) must be on or before the sheet's today, and the claim must have existed then.
        </span>
      )}
    </>
  );
}

function PersonClaims({ person }: { person: Person }) {
  const fig = useFig();
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const claims = useClaims();
  const rates = useRates();
  const floor = useSheetFloor();
  const terms = useSheetTerms();
  const today = useSheetToday();
  const reviewSla = useSheetInfo().data?.reviewSla;
  const pendingSla = useSheetInfo().data?.pendingSla;
  // the policy versions' from-dates: a claim shows the version in force on its date
  const policyVersions = useSheetInfo().data?.policyVersions;
  const late = useSheetLate();
  const periods = usePeriods();
  const queryClient = useQueryClient();
  const [form, setForm] = useState<Form>(EMPTY);
  const [editing, setEditing] = useState<number | null>(null);
  const selected = useSelectedClaims();

  const save = useMutation({
    mutationFn: (v: { id: number | null } & Form) => {
      const base = `/api/sheets/${encodeURIComponent(sheet)}`;
      const body = { amount: v.amount.trim(), date: v.date.trim(), note: v.note.trim(), corrects: v.corrects.trim(), ref: v.ref.trim(), tags: v.tags, by: user };
      return v.id === null
        ? postJson<Claim>(`${base}/people/${person.id}/claims`, body)
        : putJson<Claim>(`${base}/claims/${v.id}`, body);
    },
    onSuccess: async () => {
      setForm(EMPTY);
      setEditing(null);
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheet) });
    },
    // a refused save of the editor shows its error and hands the shared form back to adding: the
    // editor is closed (its lock released), so the next submit adds a claim rather than re-saving
    onError: (_e, v) => {
      if (v.id === null) return;
      unlock.mutate(v.id);
      setEditing((e) => (e === v.id ? null : e));
      setForm(EMPTY);
    },
  });
  const submitSave = useSubmitOnce(save);

  // a DRAFT claim from a template: its amount and note as they are now, dated as a claim with no date
  const templates = useTemplates();
  const [template, setTemplate] = useState('');
  const fromTemplate = useMutation({
    mutationFn: (name: string) =>
      postJson<Claim>(`/api/sheets/${encodeURIComponent(sheet)}/people/${person.id}/claims/from-template`, {
        template: name,
        by: user,
      }),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheet) });
    },
  });
  const submitFromTemplate = useSubmitOnce(fromTemplate);

  const mine = (claims.data ?? []).filter((c) => c.personId === person.id);

  const change = (patch: Partial<Form>) => {
    setForm((f) => ({ ...f, ...patch }));
    save.reset();
    fromTemplate.reset();
  };

  const [formSubmits, setFormSubmits] = useState(0);
  const submit = (e: FormEvent) => {
    e.preventDefault();
    fromTemplate.reset();
    setFormSubmits((n) => n + 1);
    submitSave({ id: editing, ...form });
  };

  const openEditor = (c: Claim) => {
    fromTemplate.reset();
    save.reset();
    setEditing(c.id);
    setForm({ amount: c.amount, date: c.date, note: c.note, corrects: c.corrects ?? '', ref: c.ref ?? '', tags: tagsOf(c).join(', ') });
  };

  // cancel the editor: release this user's lock on the claim
  const unlock = useMutation({
    mutationFn: (id: number) =>
      postJson<Claim>(`/api/sheets/${encodeURIComponent(sheet)}/claims/${id}/unlock`, { by: user }),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheet) });
    },
  });

  const cancel = () => {
    fromTemplate.reset();
    save.reset();
    if (editing !== null) unlock.mutate(editing);
    setEditing(null);
    setForm(EMPTY);
  };

  // the server refused to lock a claim whose editor was opened: close that editor (it holds no lock)
  const closeRefused = (id: number) => {
    // the editor's save (if one was made) is refused with it: only the claim's error shows
    save.reset();
    setEditing((e) => {
      if (e !== id) return e;
      setForm(EMPTY);
      return null;
    });
  };

  // An editor this user holds open (the claim is locked to them in the store) is shown open again
  // when the sheet is (re-)loaded.
  const restored = useRef(false);
  useEffect(() => {
    if (restored.current || !claims.data) return;
    restored.current = true;
    if (editing !== null) return;
    const held = claims.data.find((c) => c.personId === person.id && c.lockedBy === user && c.status === 'DRAFT');
    if (held) openEditor(held);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [claims.data]);

  return (
    <div data-testid="person-claims">
      <table data-testid="claims-list">
        <tbody>
          {mine.map((c) => (
            <tr key={c.id} data-testid={`claim-row-${c.id}`}>
              <td>
                <input
                  type="checkbox"
                  data-testid="claim-select"
                  checked={selected.ids.has(c.id)}
                  onChange={(e) => selected.toggle(c.id, e.target.checked)}
                />
              </td>
              <td data-testid="claim-number">{c.number ?? ''}</td>
              <td data-testid="claim-amount">{fig(c.amount)}</td>
              <td data-testid="claim-date">{c.date}</td>
              <td data-testid="claim-note">{c.note}</td>
              <td data-testid="claim-ref">{c.ref ?? ''}</td>
              <td data-testid="claim-tags">{tagsOf(c).join(', ')}</td>
              <td data-testid="claim-due">{fig(rates.isSuccess && floor && late ? claimDue(c, gradeOn(person, c.date), rates.data, floor, late) : (c.settledDue ?? ''))}</td>
              <td data-testid="claim-policy">{policyVersions ? policyVersionOn(policyVersions, c.date) : ''}</td>
              <td data-testid="claim-corrects">{c.corrects ?? ''}</td>
              <td data-testid="claim-split-from">{c.splitFrom ?? ''}</td>
              <td data-testid="claim-due-by">{terms !== undefined ? dueBy(c, terms) : ''}</td>
              <td data-testid="claim-overdue">{terms !== undefined && today ? (isOverdue(c, terms, today, graceOn(late, gradeOn(person, c.date), c.date)) ? 'yes' : 'no') : ''}</td>
              <td data-testid="claim-status">{c.status}</td>
              <td data-testid="claim-review-assigned">{c.reviewAssigned ?? ''}</td>
              <td data-testid="claim-review-late">{isReviewLate(c, reviewSla, today) ? 'yes' : 'no'}</td>
              <td data-testid="claim-pending-late">{isPendingLate(c, pendingSla, today) ? 'yes' : 'no'}</td>
              <td data-testid="claim-batch">{c.settleBatch ?? ''}</td>
              <td data-testid="claim-waived">{c.waived ? 'yes' : 'no'}</td>
              <td data-testid="claim-held">{c.held ? 'yes' : 'no'}</td>
              <td data-testid="claim-shares">{(c.shares ?? []).map((h) => `${h.name} ${h.pct}`).join(', ')}</td>
              <td data-testid="claim-stated">{c.stated ? 'yes' : 'no'}</td>
              <td data-testid="claim-deferred">{c.deferred ? 'yes' : 'no'}</td>
              <td data-testid="claim-deferred-until">{c.deferredUntil ?? ''}</td>
              <td data-testid="claim-reminded">{c.remindedOn ?? ''}</td>
              <td data-testid="claim-proofs">{c.proofs ?? 0}</td>
              <td data-testid="claim-proofs-receipt">{c.proofsReceipt ?? (c.proofs ?? 0) - (c.proofsPhoto ?? 0)}</td>
              <td data-testid="claim-proofs-photo">{c.proofsPhoto ?? 0}</td>
              <td data-testid="claim-opened-by">{c.openedBy ?? ''}</td>
              <td data-testid="claim-late-entry">{c.lateEntry ? 'yes' : 'no'}</td>
              <td data-testid="claim-period">{periodOf(periods.data ?? [], claimPeriodDate(c))?.name ?? ''}</td>
              <td>
                <ul data-testid="claim-log">
                  {(c.log ?? []).map((line, i) => (
                    <li key={i} data-testid="claim-log-line">
                      {line}
                    </li>
                  ))}
                </ul>
              </td>
              <td>
                <ul data-testid="claim-lines">
                  {(c.lines ?? []).map((line, i) => (
                    <li key={i} data-testid="claim-lines-line">
                      {line}
                    </li>
                  ))}
                </ul>
              </td>
              <td>
                <ul data-testid="claim-comments">
                  {(c.comments ?? []).map((line, i) => (
                    <li key={i} data-testid="claim-comments-line">
                      {line}
                    </li>
                  ))}
                </ul>
              </td>
              <td>
                <ClaimTimeline key={`${c.id}`} claimId={c.id} />
              </td>
              <td>
                <ClaimActions
                  claim={c}
                  editing={editing === c.id}
                  onEdit={() => openEditor(c)}
                  onEditRefused={() => closeRefused(c.id)}
                  onCancel={cancel}
                  formSubmits={formSubmits}
                />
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
          placeholder="yyyy-mm-dd (entry date, else today)"
          value={form.date}
          onChange={(e) => change({ date: e.target.value })}
        />
        <input
          data-testid="claim-form-note"
          placeholder="Note"
          value={form.note}
          onChange={(e) => change({ note: e.target.value })}
        />
        <input
          data-testid="claim-form-corrects"
          placeholder="Corrects claim no."
          value={form.corrects}
          onChange={(e) => change({ corrects: e.target.value })}
        />
        <input
          data-testid="claim-form-ref"
          placeholder="External reference"
          value={form.ref}
          onChange={(e) => change({ ref: e.target.value })}
        />
        <input
          data-testid="claim-form-tags"
          placeholder="Tags, comma separated"
          value={form.tags}
          onChange={(e) => change({ tags: e.target.value })}
        />
        <button type="submit" data-testid="claim-form-submit" disabled={save.isPending}>
          {editing === null ? 'Add claim' : 'Save claim'}
        </button>
        <select
          data-testid="claim-template-select"
          value={template}
          onChange={(e) => {
            setTemplate(e.target.value);
            fromTemplate.reset();
            save.reset();
          }}
        >
          <option value="">Template…</option>
          {(templates.data ?? []).map((t) => (
            <option key={t.id} value={t.name}>
              {t.name}
            </option>
          ))}
        </select>
        <button
          type="button"
          data-testid="claim-template-add"
          disabled={fromTemplate.isPending}
          onClick={() => {
            save.reset();
            submitFromTemplate(template);
          }}
        >
          Add from template
        </button>
        {(save.isError || fromTemplate.isError) && (
          <span data-testid="claim-form-error">
            Enter an amount (up to two decimals; a negative amount is a correction and must give the number of a settled claim of this person it corrects) and a date as yyyy-mm-dd not after the person retired; only a draft claim can be edited (not one whose due-by is in a closed period). An external reference must not already be used on the sheet.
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
