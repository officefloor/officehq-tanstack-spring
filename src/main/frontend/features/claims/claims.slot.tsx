import { useState } from 'react';
import { useColumnShown } from '../people/columns';
import { PersonRow } from '../../slots/defs/personRow';
import { SheetBody } from '../../slots/defs/sheetBody';
import { type GradeSpan, type Person, usePeople } from '../people/people';
import { fromHundredths, hundredths, NA, type Rate, rateOf, useRates } from '../rates/rates';
import { policyVersionOn, useDelegations, useRoles, useSettings } from '../access/access';
import { HttpError } from '../../api/http';
import { useCurrentUser, useSheet, useSheetToday } from '../session/session';
import { type Claim, type ClaimAction, claimable, claimed, counts, capped, dueBy, excess, reviewLate, pendingLate, figure, type Late, live, overdue, overdueFigures, agedFigures, agedTotals, settledOpenFigures, settledOpenTotals, shareParts, withParts, outstanding, score, band, overdueTotals, dueTotal, personDue, personDueOf, personCap, useBulkOpen, useBulkReassign, useBulkRedate, useBulkSettle, useBulkVoid, useClaimAction, useClaims, useDeferClaim, useRemindClaim, useCommentClaim, useAddClaimLine, useAddProof, PROOF_KINDS, type ProofKind, useReassignClaim, useShareClaim, useSplitClaim, useSettlePart, useRedateClaim, useSetDueBy, useWaiveClaim, useHoldClaim, useAssignReview, useClaimEditor, useInlineAmount, useClaimTimeline, AMOUNT, SIGNED_AMOUNT } from './claims';
import { clearSelectedClaims, selectClaim, useSelectedClaims } from './selection';
import { periodOf, usePeriods } from '../periods/periods';
import { ClaimForm } from './ClaimForm';
import { useVoidReasons } from '../voidReasons/voidReasons';
import { Fig } from '../locale/Fig';
import { useCutTotals } from '../pools/pools';

/** A claim's row: its fields, its due (fixed once settled, bound when stated, else live at the grade's rate in force on its date), its status and the buttons that change it. */
function ClaimRow({
  sheet,
  claim: c,
  rates,
  grades,
  floor,
  terms,
  today,
  latePct,
  policy,
  editing,
}: {
  sheet: string;
  claim: Claim;
  rates: Rate[] | undefined;
  grades: GradeSpan[] | undefined;
  floor: string | undefined;
  terms: string | undefined;
  today: string;
  latePct: string | undefined;
  policy: string | undefined;
  editing: boolean;
}) {
  const action = useClaimAction(sheet, c.id);
  const settings = useSettings(sheet);
  const periods = usePeriods(sheet);
  const [user] = useCurrentUser();
  // the edit button opens the editor by locking the claim on the server, which refuses a viewer, a
  // claim that is not a DRAFT, one in a closed period and one another user holds open; cancel unlocks it
  const editor = useClaimEditor(sheet, c.id);
  // a refusal the screen already knows of is shown at once, so the editor never opens for it
  const [editRefused, setEditRefused] = useState<'viewer' | 'status' | 'closed' | 'locked' | undefined>();
  const roles = useRoles(sheet);
  const delegations = useDelegations(sheet);
  const archived = useSheet({ refetchOnMount: false }).data?.archived ?? false;
  const editRefusal = () => {
    const me = user.trim();
    const viewer = roles.data?.some((r) => r.user === me && r.role === 'viewer')
      && !delegations.data?.some((d) => d.user === me && d.from <= today && today <= d.to);
    if (archived || viewer) return 'viewer';
    if (c.status !== 'DRAFT') return 'status';
    if (periodOf(periods.data, c.dueBy ?? c.date)?.closed) return 'closed';
    if (c.lockedBy != null && c.lockedBy !== me) return 'locked';
    return undefined;
  };
  const selected = useSelectedClaims(sheet).has(c.id);
  const [reason, setReason] = useState('');
  // the void reason chosen from the sheet's list: while the list is not empty, a void needs one
  const voidReasons = useVoidReasons(sheet);
  const [voidReason, setVoidReason] = useState('');
  const reassign = useReassignClaim(sheet, c.id);
  const people = usePeople(sheet);
  const [moveTo, setMoveTo] = useState('');
  // a reassign with no person chosen is refused on the row
  const [noTarget, setNoTarget] = useState(false);
  const shareClaim = useShareClaim(sheet, c.id);
  const [shareWith, setShareWith] = useState('');
  const [sharePct, setSharePct] = useState('');
  // a share with no person chosen, or a percent not a number with up to two decimals, is refused on the row
  const [badShare, setBadShare] = useState(false);
  const defer = useDeferClaim(sheet, c.id);
  const [deferDate, setDeferDate] = useState('');
  // a settle as of a date (blank: the sheet's today)
  const [settleDate, setSettleDate] = useState('');
  // a deferral with no date (or not a date) is refused on the row
  const [badDeferDate, setBadDeferDate] = useState(false);
  const proof = useAddProof(sheet, c.id);
  // the kind of the next proof added ('' when none is chosen: a receipt)
  const [proofKind, setProofKind] = useState<ProofKind | ''>('');
  const remind = useRemindClaim(sheet, c.id);
  const timeline = useClaimTimeline(sheet, c.id);
  const comment = useCommentClaim(sheet, c.id);
  const [commentText, setCommentText] = useState('');
  // an empty comment is refused on the row
  const [emptyComment, setEmptyComment] = useState(false);
  const addLine = useAddClaimLine(sheet, c.id);
  const [lineLabel, setLineLabel] = useState('');
  const [lineQty, setLineQty] = useState('');
  const [lineUnit, setLineUnit] = useState('');
  // a line with no label, a quantity not a whole number of at least 1, or a unit amount not a number
  // with up to two decimals is refused on the row
  const [badLine, setBadLine] = useState(false);
  const split = useSplitClaim(sheet, c.id);
  const [splitAmount, setSplitAmount] = useState('');
  // a split with no amount (or not an amount) is refused on the row
  const [badSplitAmount, setBadSplitAmount] = useState(false);
  const settlePart = useSettlePart(sheet, c.id);
  const [partAmount, setPartAmount] = useState('');
  // a part-settle with no amount (or not an amount) is refused on the row
  const [badPartAmount, setBadPartAmount] = useState(false);
  const redate = useRedateClaim(sheet, c.id);
  const setDueBy = useSetDueBy(sheet, c.id);
  const [newDueBy, setNewDueBy] = useState('');
  // a due-by with no date (or not a date) is refused on the row
  const [badNewDueBy, setBadNewDueBy] = useState(false);
  const waive = useWaiveClaim(sheet, c.id);
  const holdClaim = useHoldClaim(sheet, c.id);
  const assignReview = useAssignReview(sheet, c.id);
  const [reviewUser, setReviewUser] = useState('');
  // an assignment with no user is refused on the row
  const [badReviewUser, setBadReviewUser] = useState(false);
  const inline = useInlineAmount(sheet, c);
  const [inlineAmount, setInlineAmount] = useState('');
  // an inline amount that is not a number with up to two decimals is refused on the row
  const [badInlineAmount, setBadInlineAmount] = useState(false);
  const [newDate, setNewDate] = useState('');
  // a re-date with no date (or not a date) is refused on the row
  const [badNewDate, setBadNewDate] = useState(false);
  const clearErrors = () => {
    shareClaim.reset();
    setBadShare(false);
    inline.reset();
    setBadInlineAmount(false);
    redate.reset();
    setDueBy.reset();
    setBadNewDueBy(false);
    waive.reset();
    holdClaim.reset();
    assignReview.reset();
    setBadReviewUser(false);
    setBadNewDate(false);
    split.reset();
    setBadSplitAmount(false);
    settlePart.reset();
    setBadPartAmount(false);
    proof.reset();
    remind.reset();
    comment.reset();
    setEmptyComment(false);
    addLine.reset();
    setBadLine(false);
    editor.reset();
    setEditRefused(undefined);
    setNoTarget(false);
    setBadDeferDate(false);
    action.reset();
    reassign.reset();
    defer.reset();
  };
  const saveInline = () => {
    clearErrors();
    const amount = inlineAmount.trim();
    if (!SIGNED_AMOUNT.test(amount)) {
      setBadInlineAmount(true);
      return;
    }
    inline.mutate(amount, { onSuccess: () => setInlineAmount('') });
  };
  const addComment = () => {
    clearErrors();
    const text = commentText.trim();
    if (text === '') {
      setEmptyComment(true);
      return;
    }
    comment.mutate(text, { onSuccess: () => setCommentText('') });
  };
  const addClaimLine = () => {
    clearErrors();
    const line = { label: lineLabel.trim(), qty: lineQty.trim(), unit: lineUnit.trim() };
    if (line.label === '' || !/^\d+$/.test(line.qty) || Number(line.qty) < 1 || !AMOUNT.test(line.unit)) {
      setBadLine(true);
      return;
    }
    addLine.mutate(line, { onSuccess: () => { setLineLabel(''); setLineQty(''); setLineUnit(''); } });
  };
  const deferClaim = () => {
    clearErrors();
    const until = deferDate.trim();
    if (!/^\d{4}-\d{2}-\d{2}$/.test(until)) {
      setBadDeferDate(true);
      return;
    }
    defer.mutate(until, { onSuccess: () => setDeferDate('') });
  };
  const redateClaim = () => {
    clearErrors();
    const date = newDate.trim();
    if (!/^\d{4}-\d{2}-\d{2}$/.test(date)) {
      setBadNewDate(true);
      return;
    }
    redate.mutate(date, { onSuccess: () => setNewDate('') });
  };
  const setClaimDueBy = () => {
    clearErrors();
    const date = newDueBy.trim();
    if (!/^\d{4}-\d{2}-\d{2}$/.test(date)) {
      setBadNewDueBy(true);
      return;
    }
    setDueBy.mutate(date, { onSuccess: () => setNewDueBy('') });
  };
  const waiveClaim = () => {
    clearErrors();
    waive.mutate();
  };
  const assignClaimReview = () => {
    clearErrors();
    const assignee = reviewUser.trim();
    if (assignee === '') {
      setBadReviewUser(true);
      return;
    }
    assignReview.mutate(assignee, { onSuccess: () => setReviewUser('') });
  };
  const toggleHold = () => {
    clearErrors();
    holdClaim.mutate();
  };
  const splitClaim = () => {
    clearErrors();
    const amount = splitAmount.trim();
    if (!AMOUNT.test(amount)) {
      setBadSplitAmount(true);
      return;
    }
    split.mutate(amount, { onSuccess: () => setSplitAmount('') });
  };
  const settleClaimPart = () => {
    clearErrors();
    const amount = partAmount.trim();
    if (!AMOUNT.test(amount)) {
      setBadPartAmount(true);
      return;
    }
    settlePart.mutate(amount, { onSuccess: () => setPartAmount('') });
  };
  const share = () => {
    clearErrors();
    const pct = sharePct.trim();
    if (shareWith === '' || !/^\d{1,3}(\.\d{1,2})?$/.test(pct)) {
      setBadShare(true);
      return;
    }
    shareClaim.mutate({ personId: Number(shareWith), share: pct }, { onSuccess: () => { setShareWith(''); setSharePct(''); } });
  };
  const move = () => {
    clearErrors();
    if (moveTo === '') {
      setNoTarget(true);
      return;
    }
    reassign.mutate(Number(moveTo), { onSuccess: () => setMoveTo('') });
  };
  const act = (a: ClaimAction) => {
    clearErrors();
    action.mutate(a === 'reject' ? { action: a, reason } : a === 'void' ? { action: a, reason: voidReason }
      : a === 'settle' ? { action: a, on: settleDate.trim() } : { action: a },
      { onSuccess: () => { if (a === 'reject') setReason(''); if (a === 'void') setVoidReason(''); if (a === 'settle') setSettleDate(''); } });
  };
  return (
    <tr data-testid={`claim-row-${c.id}`}>
      <td>
        <input
          type="checkbox"
          data-testid="claim-select"
          aria-label="Select claim"
          checked={selected}
          onChange={(e) => selectClaim(sheet, c.id, e.target.checked)}
        />
      </td>
      <td data-testid="claim-amount"><Fig>{c.amount}</Fig></td>
      <td data-testid="claim-date">{c.date}</td>
      <td data-testid="claim-note" style={{ whiteSpace: 'pre' }}>{c.note}</td>
      <td>
        Due <span data-testid="claim-due"><Fig>{figure(c, rates, grades, floor, { terms, today, pct: latePct, policy })}</Fig></span>
      </td>
      <td>
        Policy <span data-testid="claim-policy"><Fig>{settings.data ? policyVersionOn(settings.data.policyVersions, c.date) : ''}</Fig></span>
      </td>
      <td>
        Stated <span data-testid="claim-stated"><Fig>{c.stated ? 'yes' : 'no'}</Fig></span>
      </td>
      <td>
        Period <span data-testid="claim-period"><Fig>{periodOf(periods.data, c.dueBy ?? c.date)?.name ?? ''}</Fig></span>
      </td>
      <td>
        Due by <span data-testid="claim-due-by">{dueBy(c, terms)}</span>
      </td>
      <td>
        Overdue <span data-testid="claim-overdue"><Fig>{terms === undefined || today === '' ? '' : overdue(c, terms, today) ? 'yes' : 'no'}</Fig></span>
      </td>
      <td>
        Waived <span data-testid="claim-waived"><Fig>{c.waived ? 'yes' : 'no'}</Fig></span>
      </td>
      <td>
        Review assigned <span data-testid="claim-review-assigned"><Fig>{c.reviewAssigned ?? ''}</Fig></span>
      </td>
      <td>
        Held <span data-testid="claim-held"><Fig>{c.held ? 'yes' : 'no'}</Fig></span>
      </td>
      <td>
        Review late <span data-testid="claim-review-late"><Fig>{settings.data && today !== '' ? (reviewLate(c, settings.data.reviewSla, today) ? 'yes' : 'no') : ''}</Fig></span>
      </td>
      <td>
        Pending late <span data-testid="claim-pending-late"><Fig>{settings.data && today !== '' ? (pendingLate(c, settings.data.pendingSla, today) ? 'yes' : 'no') : ''}</Fig></span>
      </td>
      <td>
        Deferred <span data-testid="claim-deferred"><Fig>{c.deferred ? 'yes' : 'no'}</Fig></span>{' '}
        until <span data-testid="claim-deferred-until">{c.deferredUntil ?? ''}</span>
      </td>
      <td>
        Reminded <span data-testid="claim-reminded">{c.reminded ?? ''}</span>
      </td>
      <td>
        Comments
        <ul>
          {(c.comments ?? []).map((line, i) => (
            <li key={i} data-testid="claim-comments-line">{line}</li>
          ))}
        </ul>
      </td>
      <td>
        Lines
        <ul>
          {(c.lines ?? []).map((line, i) => (
            <li key={i} data-testid="claim-lines-line"><Fig>{line}</Fig></li>
          ))}
        </ul>
      </td>
      <td>
        Proofs <span data-testid="claim-proofs"><Fig>{c.proofs ?? 0}</Fig></span>
        {' '}(receipts <span data-testid="claim-proofs-receipt"><Fig>{c.proofsReceipt ?? 0}</Fig></span>,
        {' '}photos <span data-testid="claim-proofs-photo"><Fig>{c.proofsPhoto ?? 0}</Fig></span>)
      </td>
      <td data-testid="claim-number">{c.number ?? ''}</td>
      <td>
        Batch <span data-testid="claim-batch"><Fig>{c.batch ?? ''}</Fig></span>
      </td>
      <td>
        Ref <span data-testid="claim-ref">{c.ref ?? ''}</span>
      </td>
      <td>
        Tags <span data-testid="claim-tags">{(c.tags ?? []).join(', ')}</span>
      </td>
      <td>
        Shares <span data-testid="claim-shares">{(c.shares ?? []).map((s) => `${s.name} ${s.share}`).join(', ')}</span>
      </td>
      <td>
        Corrects <span data-testid="claim-corrects">{c.corrects ?? ''}</span>
      </td>
      <td>
        Split from <span data-testid="claim-split-from">{c.splitFrom ?? ''}</span>
      </td>
      <td>
        Late entry <span data-testid="claim-late-entry"><Fig>{c.lateEntry ? 'yes' : 'no'}</Fig></span>
      </td>
      <td data-testid="claim-status">{c.status}</td>
      <td>
        Opened by <span data-testid="claim-opened-by">{c.openedBy ?? ''}</span>
      </td>
      <td>
        Log
        <ol data-testid="claim-log">
          {(c.log ?? []).map((line, i) => (
            <li key={i} data-testid="claim-log-line"><Fig>{line}</Fig></li>
          ))}
        </ol>
      </td>
      <td>
        <button type="button" data-testid="claim-timeline" disabled={timeline.isPending}
          onClick={() => { timeline.reset(); timeline.mutate(); }}>
          Timeline
        </button>
        <ol data-testid="claim-timeline-lines">
          {(timeline.data ?? []).map((line, i) => (
            <li key={i} data-testid="claim-timeline-line">{line}</li>
          ))}
        </ol>
      </td>
      <td>
        {editing ? (
          <button type="button" data-testid="claim-cancel" disabled={editor.isPending}
            onClick={() => { clearErrors(); editor.run('unlock'); }}>
            Cancel
          </button>
        ) : (
          <button type="button" data-testid="claim-edit" disabled={editor.isPending}
            onClick={() => {
              clearErrors();
              const refused = editRefusal();
              if (refused) setEditRefused(refused);
              else editor.run('lock');
            }}>
            Edit
          </button>
        )}{' '}
        {/* offered on every row: only a DRAFT's amount may be changed here, under the claim form's rules */}
        <input
          data-testid="claim-inline-amount"
          aria-label="New amount"
          placeholder="0.00"
          size={8}
          value={inlineAmount}
          onChange={(e) => { setInlineAmount(e.target.value); clearErrors(); }}
        />{' '}
        <button type="button" data-testid="claim-inline-save" disabled={inline.isPending} onClick={saveInline}>
          Save amount
        </button>{' '}
        {/* always offered: a change the status does not allow is refused with the claim's error */}
        <button type="button" data-testid="claim-open" disabled={action.isPending} onClick={() => act('open')}>
          Open
        </button>{' '}
        {/* settle as of a date on or before the sheet's today (blank: the sheet's today) */}
        <input
          data-testid="claim-settle-date"
          aria-label="Settle as of"
          placeholder="YYYY-MM-DD"
          size={10}
          value={settleDate}
          onChange={(e) => { setSettleDate(e.target.value); clearErrors(); }}
        />{' '}
        <button type="button" data-testid="claim-settle" disabled={action.isPending} onClick={() => act('settle')}>
          Settle
        </button>{' '}
        <select
          data-testid="claim-void-reason"
          aria-label="Reason for voiding"
          value={voidReason}
          onChange={(e) => { setVoidReason(e.target.value); clearErrors(); }}
        >
          <option value="">Void reason…</option>
          {(voidReasons.data ?? []).map((r) => (
            <option key={r} value={r}>{r}</option>
          ))}
        </select>{' '}
        <button type="button" data-testid="claim-void" disabled={action.isPending} onClick={() => act('void')}>
          Void
        </button>
        {' '}
        <button type="button" data-testid="claim-delete" disabled={action.isPending} onClick={() => act('delete')}>
          Delete
        </button>{' '}
        <button type="button" data-testid="claim-restore" disabled={action.isPending} onClick={() => act('restore')}>
          Restore
        </button>
        {/* offered on every row: only a steward may re-settle a SETTLED claim */}
        {' '}
        <button type="button" data-testid="claim-resettle" disabled={action.isPending} onClick={() => act('resettle')}>
          Re-settle
        </button>
        {/* offered on every row: only a steward may review a REVIEW claim (it is OPEN then) */}
        {' '}
        <button type="button" data-testid="claim-review" disabled={action.isPending} onClick={() => act('review')}>
          Review
        </button>
        {/* approve and reject are offered on every row too: only a PENDING claim takes them */}
        {' '}
        <button type="button" data-testid="claim-approve" disabled={action.isPending} onClick={() => act('approve')}>
          Approve
        </button>{' '}
        <input
          data-testid="claim-reject-reason"
          aria-label="Reason for rejecting"
          placeholder="Reason"
          value={reason}
          onChange={(e) => { setReason(e.target.value); clearErrors(); }}
        />{' '}
        <button type="button" data-testid="claim-reject" disabled={action.isPending} onClick={() => act('reject')}>
          Reject
        </button>{' '}
        {/* offered on every row: only a role the permission matrix allows may move a DRAFT, OPEN or PENDING claim */}
        <select
          data-testid="claim-reassign-to"
          aria-label="Move to person"
          value={moveTo}
          onChange={(e) => { setMoveTo(e.target.value); clearErrors(); }}
        >
          <option value="">Move to…</option>
          {(people.data ?? []).filter((p) => p.id !== c.personId).map((p) => (
            <option key={p.id} value={String(p.id)}>{p.name}</option>
          ))}
        </select>{' '}
        <button type="button" data-testid="claim-reassign" disabled={reassign.isPending} onClick={move}>
          Move
        </button>{' '}
        {/* offered on every row: a SETTLED, VOID or DELETED claim cannot be shared, nor shared with its own person */}
        <select
          data-testid="claim-share-select"
          aria-label="Share with person"
          value={shareWith}
          onChange={(e) => { setShareWith(e.target.value); clearErrors(); }}
        >
          <option value="">Share with…</option>
          {(people.data ?? []).map((p) => (
            <option key={p.id} value={String(p.id)}>{p.name}</option>
          ))}
        </select>{' '}
        <input
          data-testid="claim-share-pct"
          aria-label="Share percent"
          placeholder="0.00"
          size={6}
          value={sharePct}
          onChange={(e) => { setSharePct(e.target.value); clearErrors(); }}
        />{' '}
        <button type="button" data-testid="claim-share-add" disabled={shareClaim.isPending} onClick={share}>
          Share
        </button>{' '}
        {/* offered on every row: only an OPEN claim may be deferred, to a date after the sheet's today */}
        <input
          data-testid="claim-defer-date"
          aria-label="Defer until"
          placeholder="YYYY-MM-DD"
          value={deferDate}
          onChange={(e) => { setDeferDate(e.target.value); clearErrors(); }}
        />{' '}
        <button type="button" data-testid="claim-defer" disabled={defer.isPending} onClick={deferClaim}>
          Defer
        </button>
        {' '}
        {/* offered on every row: only an OPEN or PENDING claim may be reminded, once per sheet-today */}
        <button type="button" data-testid="claim-remind" disabled={remind.isPending}
          onClick={() => { clearErrors(); remind.mutate(); }}>
          Remind
        </button>
        {' '}
        {/* offered on every row: any claim may be commented; an empty comment is refused */}
        <input
          data-testid="claim-comment-text"
          aria-label="Comment"
          placeholder="Comment"
          value={commentText}
          onChange={(e) => { setCommentText(e.target.value); clearErrors(); }}
        />{' '}
        <button type="button" data-testid="claim-comment-add" disabled={comment.isPending} onClick={addComment}>
          Comment
        </button>
        {' '}
        {/* offered on every row: only a DRAFT claim, outside a closed period and not held open by another
            user, takes a line */}
        <input
          data-testid="claim-line-label"
          aria-label="Line label"
          placeholder="Label"
          value={lineLabel}
          onChange={(e) => { setLineLabel(e.target.value); clearErrors(); }}
        />{' '}
        <input
          data-testid="claim-line-qty"
          aria-label="Line quantity"
          placeholder="Qty"
          value={lineQty}
          onChange={(e) => { setLineQty(e.target.value); clearErrors(); }}
        />{' '}
        <input
          data-testid="claim-line-unit"
          aria-label="Line unit amount"
          placeholder="0.00"
          value={lineUnit}
          onChange={(e) => { setLineUnit(e.target.value); clearErrors(); }}
        />{' '}
        <button type="button" data-testid="claim-line-add" disabled={addLine.isPending} onClick={addClaimLine}>
          Add line
        </button>
        {' '}
        {/* offered on every row: a SETTLED or VOID claim, or one in a closed period, takes no proof */}
        <select
          data-testid="claim-proof-kind"
          aria-label="Proof kind"
          value={proofKind}
          onChange={(e) => { setProofKind(e.target.value as ProofKind | ''); clearErrors(); }}
        >
          <option value="">Kind (receipt)</option>
          {PROOF_KINDS.map((k) => <option key={k} value={k}>{k}</option>)}
        </select>{' '}
        <button type="button" data-testid="claim-proof" disabled={proof.isPending}
          onClick={() => { clearErrors(); proof.mutate(proofKind, { onSuccess: () => setProofKind('') }); }}>
          Add proof
        </button>
        {' '}
        {/* offered on every row: only an OPEN claim, not deferred and outside a closed period, may be split */}
        <input
          data-testid="claim-split-amount"
          aria-label="Amount to split off"
          placeholder="0.00"
          value={splitAmount}
          onChange={(e) => { setSplitAmount(e.target.value); clearErrors(); }}
        />{' '}
        <button type="button" data-testid="claim-split" disabled={split.isPending} onClick={splitClaim}>
          Split
        </button>
        {' '}
        {/* offered on every row: an OPEN claim's part is split off and settled at once */}
        <input
          data-testid="claim-settle-part-amount"
          aria-label="Amount to settle"
          placeholder="0.00"
          value={partAmount}
          onChange={(e) => { setPartAmount(e.target.value); clearErrors(); }}
        />{' '}
        <button type="button" data-testid="claim-settle-part" disabled={settlePart.isPending} onClick={settleClaimPart}>
          Settle part
        </button>
        {' '}
        {/* offered on every row: only a steward may re-date an OPEN or PENDING claim */}
        <input
          data-testid="claim-date-new"
          aria-label="New date"
          placeholder="YYYY-MM-DD"
          value={newDate}
          onChange={(e) => { setNewDate(e.target.value); clearErrors(); }}
        />{' '}
        <button type="button" data-testid="claim-redate" disabled={redate.isPending} onClick={redateClaim}>
          Re-date
        </button>
        {' '}
        {/* offered on every row: only a steward may set a DRAFT, OPEN or PENDING claim's due-by */}
        <input
          data-testid="claim-due-by-new"
          aria-label="New due-by"
          placeholder="YYYY-MM-DD"
          value={newDueBy}
          onChange={(e) => { setNewDueBy(e.target.value); clearErrors(); }}
        />{' '}
        <button type="button" data-testid="claim-set-due-by" disabled={setDueBy.isPending} onClick={setClaimDueBy}>
          Set due-by
        </button>
        {' '}
        {/* offered on every row: only a steward may waive an OPEN or PENDING claim's late charge, once */}
        <button type="button" data-testid="claim-waive" disabled={waive.isPending} onClick={waiveClaim}>
          Waive late charge
        </button>
        {' '}
        {/* offered on every row: only an OPEN or PENDING claim can be held or released */}
        <button type="button" data-testid="claim-hold" disabled={holdClaim.isPending} onClick={toggleHold}>
          {c.held ? 'Release' : 'Hold'}
        </button>
        {(badInlineAmount || inline.isError) && (
          <p data-testid="claim-error">
            {badInlineAmount
              ? 'Enter the amount (a number with up to two decimals).'
              : inline.error instanceof HttpError && inline.error.status === 400 && (c.lines ?? []).length > 0
              ? "The claim has lines: its amount is its lines added up and cannot be typed."
              : inline.error instanceof HttpError && inline.error.status === 400
              ? 'A negative amount is a correction: it must name, by number, a SETTLED claim of the same person.'
              : inline.error instanceof HttpError && inline.error.status === 403
              ? archived ? 'The sheet is archived; nothing on it can be edited.' : 'A viewer may not edit a claim.'
              : inline.error instanceof HttpError && inline.error.status === 423
              ? "The claim's due-by is inside a closed period and cannot be edited."
              : inline.error instanceof HttpError && inline.error.status === 422
              ? 'The person is retired; a claim cannot be dated after their retirement date.'
              : inline.error instanceof HttpError && inline.error.status === 409
              ? c.status !== 'DRAFT'
                ? `A ${c.status} claim cannot be edited; only a DRAFT can. To change it, void it and add a new one.`
                : `${c.lockedBy ?? 'Another user'} is editing this claim; it is locked until they save or cancel it.`
              : 'Could not save the amount.'}
          </p>
        )}
        {(badNewDate || redate.isError) && (
          <p data-testid="claim-error">
            {badNewDate
              ? 'Enter the new date for the claim (YYYY-MM-DD).'
              : redate.error instanceof HttpError && redate.error.status === 423
              ? "The claim's due-by is inside a closed period."
              : redate.error instanceof HttpError && redate.error.status === 403
              ? 'Only a steward can re-date a claim.'
              : redate.error instanceof HttpError && redate.error.status === 422
              ? "The new date is after the person's retirement."
              : redate.error instanceof HttpError && redate.error.status === 409
              ? `A ${c.status} claim cannot be re-dated; only an OPEN or PENDING one can.`
              : 'Could not re-date the claim.'}
          </p>
        )}
        {(badNewDueBy || setDueBy.isError) && (
          <p data-testid="claim-error">
            {badNewDueBy
              ? 'Enter the new due-by for the claim (YYYY-MM-DD).'
              : setDueBy.error instanceof HttpError && setDueBy.error.status === 423
              ? "The claim's due-by, or the new one, is inside a closed period."
              : setDueBy.error instanceof HttpError && setDueBy.error.status === 403
              ? archived ? 'The sheet is archived; nothing on it can be changed.' : "Only a steward can set a claim's due-by."
              : setDueBy.error instanceof HttpError && setDueBy.error.status === 409
              ? `A ${c.status} claim's due-by cannot be set; only a DRAFT, OPEN or PENDING one's can.`
              : "Could not set the claim's due-by."}
          </p>
        )}
        {waive.isError && (
          <p data-testid="claim-error">
            {waive.error instanceof HttpError && waive.error.status === 403
              ? archived ? 'The sheet is archived; nothing on it can be changed.' : 'Only a steward can waive a claim\'s late charge.'
              : waive.error instanceof HttpError && waive.error.status === 409
              ? c.waived
                ? "The claim's late charge is already waived."
                : `A ${c.status} claim's late charge cannot be waived; only an OPEN or PENDING one's can.`
              : "Could not waive the claim's late charge."}
          </p>
        )}
        {' '}
        {/* offered on every row: only a steward may assign a REVIEW claim's review to a user */}
        <input
          data-testid="claim-review-user"
          aria-label="Assign review to"
          placeholder="User"
          value={reviewUser}
          onChange={(e) => { setReviewUser(e.target.value); clearErrors(); }}
        />{' '}
        <button type="button" data-testid="claim-review-assign" disabled={assignReview.isPending} onClick={assignClaimReview}>
          Assign review
        </button>
        {(badReviewUser || assignReview.isError) && (
          <p data-testid="claim-error">
            {badReviewUser
              ? 'Enter the user to assign the review to.'
              : assignReview.error instanceof HttpError && assignReview.error.status === 403
              ? archived ? 'The sheet is archived; nothing on it can be changed.' : 'Only a steward can assign a claim\'s review.'
              : assignReview.error instanceof HttpError && assignReview.error.status === 409
              ? `A ${c.status} claim's review cannot be assigned; only a REVIEW one's can.`
              : "Could not assign the claim's review."}
          </p>
        )}
        {holdClaim.isError && (
          <p data-testid="claim-error">
            {holdClaim.error instanceof HttpError && holdClaim.error.status === 403
              ? archived ? 'The sheet is archived; nothing on it can be changed.' : 'A viewer may not hold or release a claim.'
              : holdClaim.error instanceof HttpError && holdClaim.error.status === 409
              ? `A ${c.status} claim cannot be held or released; only an OPEN or PENDING one can.`
              : 'Could not hold or release the claim.'}
          </p>
        )}
        {(badSplitAmount || split.isError) && (
          <p data-testid="claim-error">
            {badSplitAmount
              ? 'Enter the amount to split off (a number with up to two decimals).'
              : split.error instanceof HttpError && split.error.status === 423
              ? "The claim's due-by is inside a closed period."
              : split.error instanceof HttpError && split.error.status === 403
              ? 'Your role may not open a claim, so it may not split one.'
              : split.error instanceof HttpError && split.error.status === 409
              ? c.status !== 'OPEN'
                ? `A ${c.status} claim cannot be split; only an OPEN one can.`
                : c.deferred
                ? 'A deferred claim cannot be split.'
                : "The amount split off must be more than 0.00 and less than the claim's amount."
              : 'Could not split the claim.'}
          </p>
        )}
        {(badPartAmount || settlePart.isError) && (
          <p data-testid="claim-error">
            {badPartAmount
              ? 'Enter the amount to settle (a number with up to two decimals).'
              : settlePart.error instanceof HttpError && settlePart.error.status === 423
              ? "The claim's due-by is inside a closed period."
              : settlePart.error instanceof HttpError && settlePart.error.status === 403
              ? archived ? 'The sheet is archived; nothing on it can be changed.'
                : 'You may not settle part of this claim: your role may not open or settle a claim, or you opened or last edited it.'
              : settlePart.error instanceof HttpError && settlePart.error.status === 422
              ? 'The claim needs its proofs before any of it can be settled.'
              : settlePart.error instanceof HttpError && settlePart.error.status === 409
              ? c.status !== 'OPEN'
                ? `A ${c.status} claim cannot be part-settled; only an OPEN one can.`
                : c.deferred
                ? 'A deferred claim cannot be part-settled.'
                : "The amount settled must be more than 0.00 and less than the claim's amount."
              : 'Could not settle part of the claim.'}
          </p>
        )}
        {proof.isError && (
          <p data-testid="claim-error">
            {proof.error instanceof HttpError && proof.error.status === 423
              ? "The claim's due-by is inside a closed period."
              : proof.error instanceof HttpError && proof.error.status === 409
              ? `A ${c.status} claim takes no more proofs.`
              : 'Could not add a proof.'}
          </p>
        )}
        {(badLine || addLine.isError) && (
          <p data-testid="claim-error">
            {badLine || (addLine.error instanceof HttpError && addLine.error.status === 400)
              ? 'A line needs a label, a quantity (a whole number, at least 1) and a unit amount (up to two decimals).'
              : addLine.error instanceof HttpError && addLine.error.status === 403
              ? archived ? 'The sheet is archived; nothing on it can be changed.' : 'A viewer may not edit a claim.'
              : addLine.error instanceof HttpError && addLine.error.status === 423
              ? "The claim's due-by is inside a closed period and cannot be edited."
              : addLine.error instanceof HttpError && addLine.error.status === 409
              ? c.status !== 'DRAFT'
                ? `A ${c.status} claim takes no lines; only a DRAFT does.`
                : `${c.lockedBy ?? 'Another user'} is editing this claim; it is locked until they save or cancel it.`
              : 'Could not add the line.'}
          </p>
        )}
        {(emptyComment || comment.isError) && (
          <p data-testid="claim-error">
            {emptyComment || (comment.error instanceof HttpError && comment.error.status === 400)
              ? 'A comment cannot be empty.'
              : comment.error instanceof HttpError && comment.error.status === 403
              ? archived ? 'The sheet is archived; nothing on it can be changed.' : 'Your role may not comment a claim.'
              : 'Could not comment the claim.'}
          </p>
        )}
        {remind.isError && (
          <p data-testid="claim-error">
            {remind.error instanceof HttpError && remind.error.status === 409
              ? c.status !== 'OPEN' && c.status !== 'PENDING'
                ? `A ${c.status} claim cannot be reminded; only an OPEN or PENDING one can.`
                : "The claim was already reminded on the sheet's today."
              : 'Could not remind the claim.'}
          </p>
        )}
        {(badDeferDate || defer.isError) && (
          <p data-testid="claim-error">
            {badDeferDate
              ? 'Enter the date to defer the claim until (YYYY-MM-DD).'
              : defer.error instanceof HttpError && defer.error.status === 423
              ? "The claim's due-by is inside a closed period."
              : defer.error instanceof HttpError && defer.error.status === 409
              ? c.status !== 'OPEN'
                ? `A ${c.status} claim cannot be deferred; only an OPEN one can.`
                : "A claim can only be deferred to a date after the sheet's today."
              : 'Could not defer the claim.'}
          </p>
        )}
        {(badShare || shareClaim.isError) && (
          <p data-testid="claim-error">
            {badShare
              ? 'Choose the person to share the claim with and their share (a number with up to two decimals).'
              : shareClaim.error instanceof HttpError && shareClaim.error.status === 403
              ? archived ? 'The sheet is archived; nothing on it can be changed.' : 'A viewer may not share a claim.'
              : shareClaim.error instanceof HttpError && shareClaim.error.status === 409
              ? `A ${c.status} claim cannot be shared.`
              : shareClaim.error instanceof HttpError && shareClaim.error.status === 400
              ? "A share must be more than 0.00, held by someone other than the claim's own person who holds none yet, and the shares cannot total more than 100.00."
              : 'Could not share the claim.'}
          </p>
        )}
        {(noTarget || reassign.isError) && (
          <p data-testid="claim-error">
            {noTarget
              ? 'Choose the person to move the claim to.'
              : reassign.error instanceof HttpError && reassign.error.status === 403
              ? 'Your role may not move a claim to another person.'
              : reassign.error instanceof HttpError && reassign.error.status === 409
              ? `A ${c.status} claim cannot move to another person.`
              : reassign.error instanceof HttpError && reassign.error.status === 422
              ? 'The claim is dated after that person retired.'
              : reassign.error instanceof HttpError && reassign.error.status === 423
              ? "The claim's due-by is inside a closed period."
              : 'Could not move the claim.'}
          </p>
        )}
        {(editRefused || editor.isError) && (
          <p data-testid="claim-error">
            {editRefused === 'viewer' || (editor.error instanceof HttpError && editor.error.status === 403)
              ? archived ? 'The sheet is archived; nothing on it can be edited.' : 'A viewer may not edit a claim.'
              : editRefused === 'closed' || (editor.error instanceof HttpError && editor.error.status === 423)
              ? "The claim's due-by is inside a closed period and cannot be edited."
              : editRefused === 'status' || (editor.error instanceof HttpError && editor.error.status === 409 && c.status !== 'DRAFT')
              ? `A ${c.status} claim cannot be edited; only a DRAFT can. To change it, void it and add a new one.`
              : editRefused === 'locked' || (editor.error instanceof HttpError && editor.error.status === 409)
              ? `${c.lockedBy ?? 'Another user'} is editing this claim; it is locked until they save or cancel it.`
              : editor.variables === 'unlock' ? 'Could not cancel the editor.' : 'Could not edit the claim.'}
          </p>
        )}
        {action.isError && (
          <p data-testid="claim-error">
            {action.error instanceof HttpError && action.error.status === 423
              ? "The claim's due-by is inside a closed period."
              : action.error instanceof HttpError && action.error.status === 409
                && action.variables?.action === 'open' && c.status === 'DRAFT'
              ? "The person already has as many OPEN or PENDING claims in the claim's period as its cap allows."
              : action.error instanceof HttpError && action.error.status === 409
              ? action.variables?.action === 'resettle'
                ? `A ${c.status} claim cannot be re-settled; only a SETTLED one can.`
                : action.variables?.action === 'review'
                ? `A ${c.status} claim cannot be reviewed; only a REVIEW one can.`
                : action.variables?.action === 'delete'
                ? `A ${c.status} claim cannot be deleted; only a DRAFT can.`
                : action.variables?.action === 'restore'
                ? c.status === 'DELETED'
                  ? 'A deleted claim can be restored only on the day it was deleted.'
                  : `A ${c.status} claim cannot be restored; only a DELETED one can.`
                : action.variables?.action === 'void' && c.status === 'SETTLED'
                ? 'A SETTLED claim can be voided only within 7 days of its settlement.'
                : c.deferred && action.variables?.action === 'settle'
                ? `The claim is deferred until ${c.deferredUntil ?? ''} and cannot be settled before then.`
                : `A ${c.status} claim cannot be changed that way.`
              : action.error instanceof HttpError && action.error.status === 422
              ? action.variables?.action === 'open'
                ? 'The claim is due above the note threshold and needs a note before it can be opened.'
                : 'The claim is due above the proof threshold and needs a proof (one of each of the sheet\'s proof kinds) first.'
              : action.error instanceof HttpError && action.error.status === 400
              ? action.variables?.action === 'settle'
                ? "A claim can be settled only as of a date on or before the sheet's today on which it already existed."
                : action.variables?.action === 'void'
                ? 'Voiding needs a reason chosen from the list of void reasons.'
                : 'A rejection needs a reason.'
              : action.error instanceof HttpError && action.error.status === 403
              ? action.variables?.action === 'resettle'
                ? 'Only a steward can re-settle a claim.'
                : action.variables?.action === 'review'
                ? 'Only a steward can review a claim.'
                : action.variables?.action === 'approve' || action.variables?.action === 'reject'
                ? c.openedBy === user.trim()
                  ? 'Whoever opened a claim cannot approve it.'
                  : c.editedBy === user.trim()
                  ? 'Whoever last edited a claim cannot approve it.'
                  : 'Only a steward or the person\'s approver can approve or reject a pending claim.'
                : action.variables?.action === 'void' && c.status === 'SETTLED'
                ? 'Only a steward can void a settled claim.'
                : action.variables?.action === 'settle' && c.openedBy === user.trim()
                ? 'Whoever opened a claim cannot settle it.'
                : action.variables?.action === 'settle' && c.editedBy === user.trim()
                ? 'Whoever last edited a claim cannot settle it.'
                : `Your role may not ${action.variables?.action ?? 'change'} a claim.`
              : 'Could not change the claim.'}
          </p>
        )}
      </td>
    </tr>
  );
}

/** A person's claims: what they have claimed, their claims newest first, and the claim form. */
function PersonClaims({ sheet, personId }: { sheet: string; personId: number }) {
  const claims = useClaims(sheet);
  const [user] = useCurrentUser();
  const people = usePeople(sheet);
  const rates = useRates(sheet);
  const settings = useSettings(sheet).data;
  const cuts = useCutTotals(sheet);
  const floor = settings?.floor;
  const terms = settings?.terms;
  const latePct = settings?.latePct;
  const policy = settings?.policyDate;
  const mine = claims.data?.filter((c) => c.personId === personId) ?? [];
  // what counts toward the person's figures: a hold takes nothing out (it only takes their cut out of the pools)
  const today = useSheetToday();
  // but their OPEN and PENDING claims (unbound) do not once the sheet's today reaches their retirement date
  const counted = live(mine, people.data, today);
  const total = claimed(claimable(mine, people.data, today));
  const person = people.data?.find((p) => p.id === personId);
  const grade = person?.grade;
  const grades = person?.grades;
  // whether the person's due-total shows at all depends on a rate for their grade on the sheet's today
  const pct = rateOf(rates.data, grade, today);
  // the claim whose editor this user holds open (its lock), so the editor survives a re-load
  const editing = mine.find((c) => c.status === 'DRAFT' && c.lockedBy != null && c.lockedBy === user.trim());
  const lateOn: Late = { terms, today, pct: latePct, policy, cap: settings?.cap, caps: settings?.caps, cuts };
  // the parts of shared claims: the holders' parts leave the claim's own person's figures for the holders'
  const sheetLive = live(claims.data ?? [], people.data, today);
  const parts = (which?: (c: Claim) => boolean) => shareParts(personId, sheetLive, people.data, rates.data, floor, lateOn, which);
  const due = withParts(personDue(counted, pct, rates.data, grades, floor, lateOn), parts());
  // the cap in force on the date of the person's latest claim that counts
  const cap = personCap(personId, mine, people.data, lateOn);
  const late = overdueFigures(counted, lateOn, pct, rates.data, grades, floor);
  const aged = agedFigures(counted, lateOn, pct, rates.data, grades, floor);
  const ownSplit = settledOpenFigures(counted, lateOn, pct, rates.data, grades, floor);
  const settledParts = parts((c) => c.status === 'SETTLED');
  const openParts = parts(outstanding);
  const split = {
    settled: ownSplit.settled - settledParts.given + settledParts.held,
    open: ownSplit.open - openParts.given + openParts.held,
  };
  // the score's settled figures leave out corrections: only SETTLED claims that correct nothing count
  const scoreSplit = settledOpenFigures(counted.filter((c) => !c.corrects), lateOn, pct, rates.data, grades, floor);
  const personScore = score(scoreSplit.settled, late.count);
  const shown = useColumnShown();
  return (
    <>
      {shown('claimed') && (
        <td>
          Claimed <span data-testid="person-claimed"><Fig>{total}</Fig></span>
        </td>
      )}
      {/* the excess over the cap belongs to the due-total column */}
      {shown('due-total') && (
        <td>
          Due <span data-testid="person-due-total"><Fig>{dueText(capped(due, cap, cuts?.get(personId)))}</Fig></span>{' '}
          Excess <span data-testid="person-excess"><Fig>{fromHundredths(excess(due, cap, cuts?.get(personId)))}</Fig></span>
        </td>
      )}
      <td>
        Settled <span data-testid="person-settled-total"><Fig>{fromHundredths(split.settled)}</Fig></span>{' '}
        Open <span data-testid="person-open-total"><Fig>{fromHundredths(split.open)}</Fig></span>{' '}
        Claims open <span data-testid="person-claims-OPEN-count"><Fig>{mine.filter((c) => c.status === 'OPEN').length}</Fig></span>{' '}
        settled <span data-testid="person-claims-SETTLED-count"><Fig>{mine.filter((c) => c.status === 'SETTLED').length}</Fig></span>{' '}
        Score <span data-testid="person-score"><Fig>{personScore.toString()}</Fig></span>{' '}
        Band <span data-testid="person-band">{band(personScore, settings?.scoreMid, settings?.scoreHigh)}</span>
      </td>
      {(shown('overdue-count') || shown('overdue-total')) && (
        <td>
          Overdue{' '}
          {shown('overdue-count') && <><span data-testid="person-overdue-count"><Fig>{late.count}</Fig></span>{' '}</>}
          {shown('overdue-total') && <span data-testid="person-overdue-total"><Fig>{fromHundredths(late.total)}</Fig></span>}
        </td>
      )}
      <td>
        Aged 0-30 <span data-testid="person-aged-0-30"><Fig>{fromHundredths(aged.upTo30)}</Fig></span>{' '}
        31-60 <span data-testid="person-aged-31-60"><Fig>{fromHundredths(aged.upTo60)}</Fig></span>{' '}
        61+ <span data-testid="person-aged-61"><Fig>{fromHundredths(aged.over60)}</Fig></span>
      </td>
      <td>
        {/* keyed so opening an editor (or closing it) re-fills the form from that claim */}
        <ClaimForm
          key={editing ? `edit-${editing.id}` : 'add'}
          sheet={sheet}
          personId={personId}
          editing={editing}
        />
        <table data-testid="claims-list">
          <tbody>
            {mine.map((c) => (
              <ClaimRow
                key={c.id}
                sheet={sheet}
                claim={c}
                rates={rates.data}
                grades={grades}
                floor={floor}
                terms={terms}
                today={today}
                latePct={latePct}
                policy={policy}
                editing={editing?.id === c.id}
              />
            ))}
          </tbody>
        </table>
      </td>
    </>
  );
}

/** A due-total in hundredths as shown: n/a when undefined. */
function dueText(n: bigint | undefined): string {
  return n === undefined ? NA : fromHundredths(n);
}

/** The sheet's claimed-total (everyone's claims added up), due-total and overdue figures. */
function ClaimedTotal({ sheet }: { sheet: string }) {
  const claims = useClaims(sheet);
  const people = usePeople(sheet);
  const rates = useRates(sheet);
  const today = useSheetToday();
  const settings = useSettings(sheet);
  const cuts = useCutTotals(sheet);
  const loaded = claims.data && people.data && rates.data && today && settings.data;
  const lateOn: Late | undefined = settings.data
    ? { terms: settings.data.terms, today, pct: settings.data.latePct, policy: settings.data.policyDate, cap: settings.data.cap, caps: settings.data.caps, cuts } : undefined;
  const late = loaded ? overdueTotals(claims.data!, people.data!, rates.data, today, settings.data!.floor, lateOn!) : undefined;
  const split = loaded ? settledOpenTotals(claims.data!, people.data!, rates.data, settings.data!.floor, { ...lateOn!, today }) : undefined;
  const aged = loaded ? agedTotals(claims.data!, people.data!, rates.data, settings.data!.floor, { ...lateOn!, today }) : undefined;
  return (
    <section data-testid="rollup">
      Claimed total <strong data-testid="rollup-claimed-total"><Fig>{claimed(claimable(claims.data ?? [], people.data, today))}</Fig></strong>{' '}
      Due total{' '}
      <strong data-testid="rollup-due-total"><Fig>
        {loaded ? dueTotal(claims.data!, people.data!, rates.data, today, settings.data!.floor, lateOn!) : ''}
      </Fig></strong>{' '}
      Overdue <strong data-testid="rollup-overdue-count"><Fig>{late ? late.count : ''}</Fig></strong>{' '}
      Overdue total <strong data-testid="rollup-overdue-total"><Fig>{late ? fromHundredths(late.total) : ''}</Fig></strong>{' '}
      Settled total <strong data-testid="rollup-settled-total"><Fig>{split ? fromHundredths(split.settled) : ''}</Fig></strong>{' '}
      Open total <strong data-testid="rollup-open-total"><Fig>{split ? fromHundredths(split.open) : ''}</Fig></strong>{' '}
      Aged 0-30 <strong data-testid="rollup-aged-0-30"><Fig>{aged ? fromHundredths(aged.upTo30) : ''}</Fig></strong>{' '}
      31-60 <strong data-testid="rollup-aged-31-60"><Fig>{aged ? fromHundredths(aged.upTo60) : ''}</Fig></strong>{' '}
      61+ <strong data-testid="rollup-aged-61"><Fig>{aged ? fromHundredths(aged.over60) : ''}</Fig></strong>
      {claims.isError && <p data-testid="claims-error">Could not load the claims.</p>}
    </section>
  );
}

/** Open the selected claims together: how many were opened and how many were refused. */
function BulkOpen({ sheet }: { sheet: string }) {
  const selected = useSelectedClaims(sheet);
  const open = useBulkOpen(sheet);
  return (
    <section data-testid="bulk-claims">
      <button
        type="button"
        data-testid="bulk-open"
        disabled={open.isPending}
        onClick={() => {
          open.reset();
          open.mutate([...selected], { onSuccess: () => clearSelectedClaims(sheet) });
        }}
      >
        Open selected ({selected.size})
      </button>{' '}
      {open.isSuccess && (
        <>
          Opened <span data-testid="bulk-opened"><Fig>{open.data.opened}</Fig></span>{' '}
          Refused <span data-testid="bulk-refused"><Fig>{open.data.refused}</Fig></span>
        </>
      )}
      {open.isError && <p data-testid="bulk-open-error">Could not open the selected claims.</p>}
    </section>
  );
}

/** Settle the selected claims together: how many were settled (PENDING counts) and how many were refused. */
function BulkSettle({ sheet }: { sheet: string }) {
  const selected = useSelectedClaims(sheet);
  const settle = useBulkSettle(sheet);
  const lastBatch = useSheet({ refetchOnMount: false }).data?.lastBatch;
  return (
    <section data-testid="bulk-settle-claims">
      <button
        type="button"
        data-testid="bulk-settle"
        disabled={settle.isPending}
        onClick={() => {
          settle.reset();
          settle.mutate([...selected], { onSuccess: () => clearSelectedClaims(sheet) });
        }}
      >
        Settle selected ({selected.size})
      </button>{' '}
      Last batch <span data-testid="bulk-settle-batch"><Fig>{lastBatch ?? ''}</Fig></span>{' '}
      {settle.isSuccess && (
        <>
          Settled <span data-testid="bulk-settled"><Fig>{settle.data.settled}</Fig></span>{' '}
          Refused <span data-testid="bulk-settle-refused"><Fig>{settle.data.refused}</Fig></span>
        </>
      )}
      {settle.isError && <p data-testid="bulk-settle-error">Could not settle the selected claims.</p>}
    </section>
  );
}

/** Move the selected claims together to one person: how many were moved and how many were refused. */
function BulkReassign({ sheet }: { sheet: string }) {
  const selected = useSelectedClaims(sheet);
  const people = usePeople(sheet);
  const move = useBulkReassign(sheet);
  const [to, setTo] = useState('');
  const [noTarget, setNoTarget] = useState(false);
  return (
    <section data-testid="bulk-reassign-claims">
      <select
        data-testid="bulk-reassign-to"
        aria-label="Move selected to person"
        value={to}
        onChange={(e) => { setTo(e.target.value); setNoTarget(false); }}
      >
        <option value="">Move to…</option>
        {(people.data ?? []).map((p) => (
          <option key={p.id} value={String(p.id)}>{p.name}</option>
        ))}
      </select>{' '}
      <button
        type="button"
        data-testid="bulk-reassign"
        disabled={move.isPending}
        onClick={() => {
          move.reset();
          if (to === '') {
            setNoTarget(true);
            return;
          }
          setNoTarget(false);
          move.mutate({ ids: [...selected], personId: Number(to) }, { onSuccess: () => clearSelectedClaims(sheet) });
        }}
      >
        Move selected ({selected.size})
      </button>{' '}
      {move.isSuccess && (
        <>
          Moved <span data-testid="bulk-reassigned"><Fig>{move.data.reassigned}</Fig></span>{' '}
          Refused <span data-testid="bulk-reassign-refused"><Fig>{move.data.refused}</Fig></span>
        </>
      )}
      {(noTarget || move.isError) && (
        <p data-testid="bulk-reassign-error">
          {noTarget ? 'Choose the person to move the selected claims to.' : 'Could not move the selected claims.'}
        </p>
      )}
    </section>
  );
}

/** Re-date the selected claims together to one date: how many were re-dated and how many were refused. */
function BulkRedate({ sheet }: { sheet: string }) {
  const selected = useSelectedClaims(sheet);
  const redate = useBulkRedate(sheet);
  const [date, setDate] = useState('');
  return (
    <section data-testid="bulk-redate-claims">
      <input
        type="date"
        data-testid="bulk-redate-date"
        aria-label="Re-date selected to"
        value={date}
        onChange={(e) => { setDate(e.target.value); redate.reset(); }}
      />{' '}
      <button
        type="button"
        data-testid="bulk-redate"
        disabled={redate.isPending}
        onClick={() => {
          redate.reset();
          redate.mutate({ ids: [...selected], date }, { onSuccess: () => clearSelectedClaims(sheet) });
        }}
      >
        Re-date selected ({selected.size})
      </button>{' '}
      {redate.isSuccess && (
        <>
          Re-dated <span data-testid="bulk-redated"><Fig>{redate.data.redated}</Fig></span>{' '}
          Refused <span data-testid="bulk-redate-refused"><Fig>{redate.data.refused}</Fig></span>
        </>
      )}
      {redate.isError && <p data-testid="bulk-redate-error">Could not re-date the selected claims.</p>}
    </section>
  );
}

/** Void the selected claims together, with a reason when the sheet has void reasons: how many were
 *  voided and how many were refused. */
function BulkVoid({ sheet }: { sheet: string }) {
  const selected = useSelectedClaims(sheet);
  const reasons = useVoidReasons(sheet);
  const voidAll = useBulkVoid(sheet);
  const [reason, setReason] = useState('');
  const listed = reasons.data ?? [];
  return (
    <section data-testid="bulk-void-claims">
      {listed.length > 0 && (
        <>
          <select
            data-testid="bulk-void-reason"
            aria-label="Reason for voiding the selected claims"
            value={reason}
            onChange={(e) => { setReason(e.target.value); voidAll.reset(); }}
          >
            <option value="">Void reason…</option>
            {listed.map((r) => (
              <option key={r} value={r}>{r}</option>
            ))}
          </select>{' '}
        </>
      )}
      <button
        type="button"
        data-testid="bulk-void"
        disabled={voidAll.isPending}
        onClick={() => {
          voidAll.reset();
          voidAll.mutate({ ids: [...selected], reason: listed.includes(reason) ? reason : '' }, {
            onSuccess: () => { clearSelectedClaims(sheet); setReason(''); },
          });
        }}
      >
        Void selected ({selected.size})
      </button>{' '}
      {voidAll.isSuccess && (
        <>
          Voided <span data-testid="bulk-voided"><Fig>{voidAll.data.voided}</Fig></span>{' '}
          Refused <span data-testid="bulk-void-refused"><Fig>{voidAll.data.refused}</Fig></span>
        </>
      )}
      {voidAll.isError && <p data-testid="bulk-void-error">Could not void the selected claims.</p>}
    </section>
  );
}

export const contributions = [
  PersonRow.fill({ order: 10, Component: PersonClaims }),
  SheetBody.fill({ order: 20, Component: ClaimedTotal }),
  SheetBody.fill({ order: 25, Component: BulkOpen }),
  SheetBody.fill({ order: 26, Component: BulkSettle }),
  SheetBody.fill({ order: 27, Component: BulkReassign }),
  SheetBody.fill({ order: 28, Component: BulkRedate }),
  SheetBody.fill({ order: 29, Component: BulkVoid }),
];
