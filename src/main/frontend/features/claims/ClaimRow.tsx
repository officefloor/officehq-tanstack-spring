import { useFigure } from '../locale/useLocale';
import { useRef, useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { HttpError, getJson, postJson, putJson } from '../../api/http';
import { dueOf, hundredths, showHundredths } from '../rates/useRates';
import type { FloorOn, Late } from './figure';
import { flooredDue, halfOf, lateCharge } from './figure';
import type { Claim } from './useClaims';
import { claimsKey, isBound, isPendingLate, isReviewLate } from './useClaims';
import { policyVersionOn, useSettings } from '../settings/useSettings';
import { setClaimSelected, useClaimSelection } from './useClaimSelection';
import { usePeople } from '../people/usePeople';
import { periodOf, usePeriods } from '../periods/usePeriods';
import { isViewerOn, useDelegations, useRoles } from '../roles/useRoles';
import { useSheet } from '../sheet/useSheet';
import { useVoidReasons } from '../voidReasons/useVoidReasons';

/**
 * The due a claim shows: its settled figure, else the figure its person's last statement bound it
 * to, else its rate figure at the rate in force on its date raised to at least the floor in force on its
 * date; with the late charge (on that floored figure) on top while it is OPEN and overdue. A correction has neither floor nor late charge.
 */
export function shownDue(claim: Claim, pct: string | undefined, floor: FloorOn, late: Late): string {
  if (claim.settledDue !== null) return claim.settledDue;
  let figure: bigint;
  if (isBound(claim)) {
    // The due shown when the statement was taken, late charge and floor included.
    return claim.statedDue === null ? 'n/a' : claim.statedDue;
  } else {
    if (pct === undefined) return 'n/a';
    figure = dueOf(hundredths(claim.amount), hundredths(pct), halfOf(claim.roundsOn, late));
  }
  const floored = flooredDue(claim, figure, floor);
  return showHundredths(floored + lateCharge(claim, floored, late));
}

type StatusAction = 'open' | 'review' | 'settle' | 'void' | 'approve' | 'reject' | 'resettle' | 'proof' | 'remind' | 'waive' | 'hold' | 'delete' | 'restore';

/**
 * One claim in a person's list: its values, its status and the buttons that move it on. A change
 * its status does not allow is refused by the server (409), which shows the claim's error; the
 * error goes as soon as the next action on the claim is taken. Settling is refused to the user who
 * opened the claim (403); a clerk settling one whose due is above the clerk limit makes it PENDING.
 * Opening a claim whose due is above the review threshold on its date makes it REVIEW instead: a
 * steward's Review makes it OPEN (403 for anyone else).
 * A steward approves a PENDING claim (not one they opened) or rejects it with a reason (403 for
 * anyone else). A steward re-settles a SETTLED claim at the figure it would have today as an open
 * claim bound by no statement (403 for anyone else). Add proof raises the claim's proofs count by one,
 * a proof of the kind chosen (receipt or photo; none chosen: a receipt), and the row shows the count of
 * each kind beside the total (409 for a SETTLED or VOID claim); one whose due is above the proof
 * threshold in force on its date cannot be settled or approved while it has none, nor, while the sheet
 * has proof kinds, while it lacks a proof of any listed kind (422). Only a DRAFT claim outside a closed period
 * can be edited, and not by a viewer: pressing Edit on any other shows the claim's error instead of
 * opening its editor. A steward waives an OPEN or PENDING claim's late charge (403 for anyone
 * else, 409 for any other status or one already waived): it bears none from then on. The hold toggle holds an OPEN or PENDING claim, or releases a held one
 * (409 for any other status); while held and not bound by a statement it counts in no live total. Opening the editor locks the claim for other users (their Edit is refused,
 * 423) until it is saved or cancelled, or the sheet's today changes.
 */
export function ClaimRow({ sheetId, user, claim, pct, floor, late, period, dueBy, overdue, deferred, editing, onEdit, onCancel }: {
  sheetId: string;
  user: string;
  claim: Claim;
  pct: string | undefined;
  /** The floor in force on a date, in hundredths. */
  floor: FloorOn;
  /** What the claim's late charge depends on. */
  late: Late;
  /** The name of the period whose dates contain the claim's due-by; empty when none does. */
  period: string;
  /** The claim's due-by: fixed when it was created. */
  dueBy: string;
  /** Whether the claim is OPEN with its due-by before the sheet's today. */
  overdue: boolean;
  /** Whether the claim is deferred: open, with its deferred-until date after the sheet's today. */
  deferred: boolean;
  editing: boolean;
  onEdit: () => void;
  onCancel: () => void;
}) {
  const fig = useFigure();
  const queryClient = useQueryClient();
  const change = useMutation({
    mutationFn: (action: StatusAction) =>
      postJson<Claim>(`/api/sheets/${encodeURIComponent(sheetId)}/claims/${claim.id}/${action}`,
        action === 'reject' ? { user, reason }
          : action === 'void' ? { user, reason: voidReason === '' ? null : voidReason }
          : action === 'proof' ? { user, kind: proofKind === '' ? null : proofKind }
          : action === 'settle' ? { user, on: settleOn === '' ? null : settleOn }
          : { user }),
    onSuccess: (_data, action) => {
      // A proof added: the kind chosen goes back to none (receipt) for the next one.
      if (action === 'proof') setProofKind('');
      // Settled: the as-of date goes back to none (settle as of today) for the next one.
      if (action === 'settle') setSettleOn('');
      return queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
    },
  });
  // Settle as of a date on or before the sheet's today (none: as of today), its due frozen as it stood then.
  const [settleOn, setSettleOn] = useState('');
  // The kind of the next proof: receipt or photo ('': none chosen, a receipt).
  const [proofKind, setProofKind] = useState<'' | 'receipt' | 'photo'>('');
  // While the sheet has void reasons, a void needs one chosen from them (422 otherwise).
  const voidReasons = useVoidReasons(sheetId).data ?? [];
  const [voidReason, setVoidReason] = useState('');
  // A steward moves a DRAFT, OPEN or PENDING claim to another person (403 for a clerk, 409 otherwise).
  const people = usePeople(sheetId).data ?? [];
  const others = people.filter((p) => p.id !== claim.personId);
  const [moveTo, setMoveTo] = useState('');
  const move = useMutation({
    mutationFn: (personId: number) =>
      postJson<Claim>(`/api/sheets/${encodeURIComponent(sheetId)}/claims/${claim.id}/reassign`, { user, personId }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
  });
  // An OPEN claim is deferred until a date after the sheet's today (409 otherwise).
  const [deferUntil, setDeferUntil] = useState('');
  const defer = useMutation({
    mutationFn: (until: string) =>
      postJson<Claim>(`/api/sheets/${encodeURIComponent(sheetId)}/claims/${claim.id}/defer`, { user, until }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
  });
  // An OPEN claim splits an amount (above 0.00, below its own) off into a new OPEN claim.
  const [splitAmount, setSplitAmount] = useState('');
  const split = useMutation({
    mutationFn: (amount: string) =>
      postJson<Claim>(`/api/sheets/${encodeURIComponent(sheetId)}/claims/${claim.id}/split`, { user, amount }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
  });
  // An OPEN claim part-settles: an amount is split off it and the new claim settled at once.
  const [partAmount, setPartAmount] = useState('');
  const part = useMutation({
    mutationFn: (amount: string) =>
      postJson<Claim>(`/api/sheets/${encodeURIComponent(sheetId)}/claims/${claim.id}/settle-part`, { user, amount }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
  });
  // A steward re-dates an OPEN or PENDING claim (403 for anyone else, 409 otherwise).
  const [newDate, setNewDate] = useState('');
  const redate = useMutation({
    mutationFn: (date: string) =>
      postJson<Claim>(`/api/sheets/${encodeURIComponent(sheetId)}/claims/${claim.id}/redate`, { user, date }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
  });
  // A steward sets a DRAFT, OPEN or PENDING claim's due-by directly (403 for anyone else, 409 otherwise).
  const [newDueBy, setNewDueBy] = useState('');
  const setDue = useMutation({
    mutationFn: (dueBy: string) =>
      postJson<Claim>(`/api/sheets/${encodeURIComponent(sheetId)}/claims/${claim.id}/due-by`, { user, dueBy }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
  });
  // A steward assigns a REVIEW claim's review to a user (403 for anyone else, 422 for a blank
  // user, 409 for any other status).
  const [reviewUser, setReviewUser] = useState('');
  const assign = useMutation({
    mutationFn: (assignee: string) =>
      postJson<Claim>(`/api/sheets/${encodeURIComponent(sheetId)}/claims/${claim.id}/assign-review`, { user, assignee }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
  });
  // The edit button opens the claim's editor and locks the claim against other users' edits until
  // the editor is saved or cancelled (or the sheet's today changes). A claim that cannot be edited
  // — not a DRAFT, dated in a closed period, on an archived sheet, pressed by a viewer, or locked by
  // another user as the list last read shows — is refused at once and takes no lock; the server
  // judges the lock again, and a lock it refuses shows the claim's error too (a save is then refused).
  const roles = useRoles(sheetId).data ?? [];
  const delegations = useDelegations(sheetId).data ?? [];
  const sheet = useSheet(sheetId).data;
  const settingsData = useSettings(sheetId).data;
  const reviewSla = settingsData?.reviewSla;
  const pendingSla = useSettings(sheetId).data?.pendingSla;
  // Shown as deferred while its deferred-until date is after the sheet's today, whatever its status
  // since (only an open one counts as deferred in the figures), unless a statement binds it: its
  // deferral then waits for the binding to end.
  const shownDeferred = deferred || (claim.deferredUntil !== null && sheet?.today !== undefined
    && sheet.today < claim.deferredUntil && !isBound(claim));
  const periodClosed = periodOf(usePeriods(sheetId).data, claim.dueBy)?.closed ?? false;
  // The lock request in flight, so a cancel releases the lock only after it is taken.
  const locking = useRef<Promise<unknown>>(Promise.resolve());
  const lock = useMutation({
    mutationFn: () => {
      const taking = postJson<Claim>(`/api/sheets/${encodeURIComponent(sheetId)}/claims/${claim.id}/lock`, { user });
      locking.current = taking.catch(() => undefined);
      return taking;
    },
    onSettled: () => queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
  });
  // Cancel closes the editor at once and releases the lock behind it.
  const unlock = useMutation({
    mutationFn: () => locking.current.then(() =>
      postJson<Claim>(`/api/sheets/${encodeURIComponent(sheetId)}/claims/${claim.id}/unlock`, { user })),
    onSettled: () => queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
  });
  type Refusal = 'status' | 'closed' | 'viewer' | 'locked';
  const [refusal, setRefusal] = useState<Refusal | null>(null);
  const lockRefusal: Refusal | null = !lock.isError ? null
    : lock.error instanceof HttpError && lock.error.status === 403 ? 'viewer'
    : lock.error instanceof HttpError && lock.error.status === 423 ? 'locked'
    : claim.status !== 'DRAFT' ? 'status' : 'closed';
  const editRefusal = refusal ?? lockRefusal;
  const editRefused = editRefusal !== null;
  const setEditRefused = (refused: boolean) => { if (!refused) { setRefusal(null); lock.reset(); } };
  const pressEdit = () => {
    setEditRefused(false);
    const me = user.trim();
    const why: Refusal | null =
      isViewerOn(roles, delegations, me, sheet?.today) ? 'viewer'
      : claim.status !== 'DRAFT' ? 'status'
      : periodClosed || sheet?.archived ? 'closed'
      : claim.lockedBy != null && claim.lockedBy !== me ? 'locked'
      : null;
    if (why !== null) {
      setRefusal(why);
      return;
    }
    onEdit();
    lock.mutate();
  };
  // A DRAFT claim's amount saved from the row itself: the same save as the claim form's (its date,
  // note and correction kept), so the same rules refuse it — the amount's form, a claim that is not
  // a DRAFT, one locked by another user's editor, one in a closed period, a viewer — and the claim's
  // error shows the refusal.
  const [inlineAmount, setInlineAmount] = useState('');
  const inline = useMutation({
    mutationFn: (amount: string) =>
      putJson<Claim>(`/api/sheets/${encodeURIComponent(sheetId)}/claims/${claim.id}`, {
        amount, date: claim.date, note: claim.note ?? '', corrects: claim.corrects, ref: claim.ref, user,
      }),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
      // The save unlocked the claim: an editor this user had open on it closes.
      if (editing) onCancel();
    },
  });
  const saveInline = () => {
    setEditRefused(false);
    change.reset(); defer.reset(); move.reset(); split.reset(); part.reset(); redate.reset(); setDue.reset(); assign.reset();
    inline.reset(); share.reset(); comment.reset(); line.reset(); share.reset();
    inline.mutate(inlineAmount.trim());
  };
  // Any user who may change the sheet comments on the claim; an empty comment is refused (422).
  const [commentText, setCommentText] = useState('');
  const comment = useMutation({
    mutationFn: (text: string) =>
      postJson<Claim>(`/api/sheets/${encodeURIComponent(sheetId)}/claims/${claim.id}/comments`, { user, text }),
    onSuccess: () => { setCommentText(''); return queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }); },
  });
  const addComment = () => {
    setEditRefused(false);
    change.reset(); defer.reset(); move.reset(); split.reset(); part.reset(); redate.reset(); setDue.reset(); assign.reset(); inline.reset(); share.reset(); comment.reset(); line.reset(); share.reset();
    comment.mutate(commentText);
  };
  // The claim's timeline: the audit lines about it, newest first, exactly as the file holds them
  // (those carrying its number; for a claim with no number, those naming its person, amount and
  // date together). Each press reads the file afresh; it records nothing.
  const timeline = useMutation({
    mutationFn: () =>
      getJson<string[]>(`/api/sheets/${encodeURIComponent(sheetId)}/audit/claims/${claim.id}`),
  });
  const showTimeline = () => {
    timeline.reset(); share.reset();
    timeline.mutate();
  };

  // A DRAFT claim takes lines (label, whole quantity at least 1, unit amount with two decimals):
  // its amount becomes their total. Refused for any other status, a closed period, or a claim
  // another user has locked; adding one counts as editing the claim.
  const [lineLabel, setLineLabel] = useState('');
  const [lineQty, setLineQty] = useState('');
  const [lineUnit, setLineUnit] = useState('');
  const line = useMutation({
    mutationFn: (l: { label: string; qty: string; unit: string }) =>
      postJson<Claim>(`/api/sheets/${encodeURIComponent(sheetId)}/claims/${claim.id}/lines`, { user, ...l }),
    onSuccess: () => {
      setLineLabel(''); setLineQty(''); setLineUnit('');
      return queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
    },
  });
  const addLine = () => {
    setEditRefused(false);
    change.reset(); defer.reset(); move.reset(); split.reset(); part.reset(); redate.reset(); setDue.reset(); assign.reset(); inline.reset(); share.reset(); comment.reset(); line.reset(); share.reset();
    line.mutate({ label: lineLabel, qty: lineQty.trim(), unit: lineUnit.trim() });
  };
  const lineInput = (set: (v: string) => void) => (e: { target: { value: string } }) => {
    change.reset(); defer.reset(); move.reset(); split.reset(); part.reset(); redate.reset(); setDue.reset(); assign.reset(); inline.reset(); share.reset(); comment.reset(); line.reset(); share.reset();
    setEditRefused(false); set(e.target.value);
  };
  // A claim is shared with another person on the sheet, who holds a share percent (two decimals,
  // above 0.00) of its due. Refused for its own person, a person already holding a share, shares
  // totalling above 100.00, and a SETTLED, VOID or DELETED claim.
  const [shareWith, setShareWith] = useState('');
  const [sharePct, setSharePct] = useState('');
  const share = useMutation({
    mutationFn: (s: { personId: number; share: string }) =>
      postJson<Claim>(`/api/sheets/${encodeURIComponent(sheetId)}/claims/${claim.id}/shares`, { user, ...s }),
    onSuccess: () => {
      setShareWith(''); setSharePct('');
      return queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
    },
  });
  const shareInput = (set: (v: string) => void) => (e: { target: { value: string } }) => {
    change.reset(); defer.reset(); move.reset(); split.reset(); part.reset(); redate.reset(); setDue.reset(); assign.reset(); inline.reset(); comment.reset(); line.reset(); share.reset();
    setEditRefused(false); set(e.target.value);
  };
  const addShare = () => {
    setEditRefused(false);
    change.reset(); defer.reset(); move.reset(); split.reset(); part.reset(); redate.reset(); setDue.reset(); assign.reset(); inline.reset(); comment.reset(); line.reset(); share.reset();
    share.mutate({ personId: Number(shareWith), share: sharePct.trim() });
  };
  const [reason, setReason] = useState('');
  const selected = useClaimSelection(sheetId).has(claim.id);
  const act = (action: StatusAction) => () => {
    setEditRefused(false);
    defer.reset();
    move.reset(); split.reset(); part.reset(); redate.reset(); setDue.reset(); assign.reset(); inline.reset(); share.reset(); comment.reset(); line.reset(); share.reset();
    change.reset();
    change.mutate(action);
  };
  const deferClaim = () => {
    setEditRefused(false);
    change.reset();
    move.reset(); split.reset(); part.reset(); redate.reset(); setDue.reset(); assign.reset(); inline.reset(); share.reset(); comment.reset(); line.reset(); share.reset();
    defer.reset();
    defer.mutate(deferUntil.trim());
  };
  const splitClaim = () => {
    setEditRefused(false);
    change.reset();
    defer.reset();
    move.reset(); split.reset(); part.reset(); redate.reset(); setDue.reset(); assign.reset(); inline.reset(); share.reset(); comment.reset(); line.reset(); share.reset();
    split.mutate(splitAmount.trim());
  };
  const settlePart = () => {
    setEditRefused(false);
    change.reset();
    defer.reset();
    move.reset(); split.reset(); part.reset(); redate.reset(); setDue.reset(); assign.reset(); inline.reset(); share.reset(); comment.reset(); line.reset(); share.reset();
    part.mutate(partAmount.trim());
  };
  const redateClaim = () => {
    setEditRefused(false);
    change.reset();
    defer.reset();
    move.reset(); split.reset(); part.reset(); redate.reset(); setDue.reset(); assign.reset(); inline.reset(); share.reset(); comment.reset(); line.reset(); share.reset();
    redate.mutate(newDate.trim());
  };
  const setDueByClaim = () => {
    setEditRefused(false);
    change.reset();
    defer.reset();
    move.reset(); split.reset(); part.reset(); redate.reset(); setDue.reset(); assign.reset(); inline.reset(); share.reset(); comment.reset(); line.reset(); share.reset();
    setDue.mutate(newDueBy.trim());
  };
  const assignReview = () => {
    setEditRefused(false);
    change.reset();
    defer.reset();
    move.reset(); split.reset(); part.reset(); redate.reset(); setDue.reset(); assign.reset(); inline.reset(); share.reset(); comment.reset(); line.reset(); share.reset();
    assign.mutate(reviewUser.trim());
  };
  const reassign = () => {
    setEditRefused(false);
    defer.reset();
    change.reset();
    move.reset(); split.reset(); part.reset(); redate.reset(); setDue.reset(); assign.reset(); inline.reset(); share.reset(); comment.reset(); line.reset(); share.reset();
    const target = others.find((p) => String(p.id) === moveTo) ?? others[0];
    if (target !== undefined) move.mutate(target.id);
  };

  return (
    <li data-testid={`claim-row-${claim.id}`}>
      <input
        type="checkbox"
        data-testid="claim-select"
        aria-label="Select claim"
        checked={selected}
        onChange={(e) => setClaimSelected(sheetId, claim.id, e.target.checked)}
      />{' '}
      <span data-testid="claim-amount">{fig(claim.amount)}</span>{' '}
      <span data-testid="claim-date">{claim.date}</span>{' '}
      <span data-testid="claim-note">{claim.note}</span>{' '}
      <span>ref </span><span data-testid="claim-ref">{claim.ref ?? ''}</span>{' '}
      <span>tags </span><span data-testid="claim-tags">{(claim.tags ?? []).join(', ')}</span>{' '}
      <span>due </span><span data-testid="claim-due">{fig(shownDue(claim, pct, floor, late))}</span>{' '}
      <span>due by </span><span data-testid="claim-due-by">{dueBy}</span>{' '}
      <span>overdue </span><span data-testid="claim-overdue">{overdue ? 'yes' : 'no'}</span>{' '}
      <span>period </span><span data-testid="claim-period">{period}</span>{' '}
      <span>#</span><span data-testid="claim-number">{claim.number ?? ''}</span>{' '}
      <span data-testid="claim-status">{claim.status}</span>{' '}
      <span>policy v</span><span data-testid="claim-policy">{policyVersionOn(settingsData, claim.date)}</span>{' '}
      <span>review late </span><span data-testid="claim-review-late">{isReviewLate(claim, reviewSla, sheet?.today) ? 'yes' : 'no'}</span>{' '}
      <span>pending late </span><span data-testid="claim-pending-late">{isPendingLate(claim, pendingSla, sheet?.today) ? 'yes' : 'no'}</span>{' '}
      <span>review assigned </span><span data-testid="claim-review-assigned">{claim.reviewAssigned ?? ''}</span>{' '}
      <span>batch </span><span data-testid="claim-batch">{claim.settleBatch ?? ''}</span>{' '}
      <span>stated </span><span data-testid="claim-stated">{claim.stated ? 'yes' : 'no'}</span>{' '}
      <span>opened by </span><span data-testid="claim-opened-by">{claim.openedBy ?? ''}</span>{' '}
      <span>corrects #</span><span data-testid="claim-corrects">{claim.corrects ?? ''}</span>{' '}
      <span>deferred </span><span data-testid="claim-deferred">{shownDeferred ? 'yes' : 'no'}</span>{' '}
      <span>until </span><span data-testid="claim-deferred-until">{claim.deferredUntil ?? ''}</span>{' '}
      <span>split from #</span><span data-testid="claim-split-from">{claim.splitFrom ?? ''}</span>{' '}
      <span>late entry </span><span data-testid="claim-late-entry">{claim.lateEntry ? 'yes' : 'no'}</span>{' '}
      <span>waived </span><span data-testid="claim-waived">{claim.waived ? 'yes' : 'no'}</span>{' '}
      <button type="button" data-testid="claim-waive" disabled={change.isPending} onClick={act('waive')}>Waive late charge</button>{' '}
      <span>held </span><span data-testid="claim-held">{claim.held ? 'yes' : 'no'}</span>{' '}
      <button type="button" data-testid="claim-hold" disabled={change.isPending} onClick={act('hold')}>{claim.held ? 'Release' : 'Hold'}</button>{' '}
      <span>proofs </span><span data-testid="claim-proofs">{claim.proofs}</span>{' '}
      <span>(receipt </span><span data-testid="claim-proofs-receipt">{claim.proofKinds?.receipt ?? claim.proofs}</span>
      <span>, photo </span><span data-testid="claim-proofs-photo">{claim.proofKinds?.photo ?? 0}</span><span>)</span>{' '}
      <select
        data-testid="claim-proof-kind"
        aria-label="Proof kind"
        value={proofKind}
        onChange={(e) => { change.reset(); setProofKind(e.target.value as '' | 'receipt' | 'photo'); }}
      >
        <option value="">Kind: none (receipt)</option>
        <option value="receipt">receipt</option>
        <option value="photo">photo</option>
      </select>{' '}
      <button type="button" data-testid="claim-proof" disabled={change.isPending} onClick={act('proof')}>Add proof</button>{' '}
      <span>reminded </span><span data-testid="claim-reminded">{claim.reminded ?? ''}</span>{' '}
      <button type="button" data-testid="claim-remind" disabled={change.isPending} onClick={act('remind')}>Remind</button>{' '}
      <ol data-testid="claim-log" aria-label="Status log">
        {claim.log.map((line, i) => <li key={i} data-testid="claim-log-line">{line}</li>)}
      </ol>{' '}
      <button type="button" data-testid="claim-timeline" disabled={timeline.isPending} onClick={showTimeline}>Timeline</button>{' '}
      {timeline.isError && <span role="alert" data-testid="claim-timeline-error">The timeline could not be read.</span>}
      <ol aria-label="Timeline">
        {(timeline.data ?? []).map((line, i) => <li key={i} data-testid="claim-timeline-line">{line}</li>)}
      </ol>
      <ol data-testid="claim-comments" aria-label="Comments">
        {(claim.comments ?? []).map((line, i) => <li key={i} data-testid="claim-comments-line">{line}</li>)}
      </ol>{' '}
      <ol data-testid="claim-lines" aria-label="Lines">
        {(claim.lines ?? []).map((l, i) => <li key={i} data-testid="claim-lines-line">{l}</li>)}
      </ol>{' '}
      <input data-testid="claim-line-label" aria-label="Line label" placeholder="label"
        value={lineLabel} onChange={lineInput(setLineLabel)} />{' '}
      <input data-testid="claim-line-qty" aria-label="Line quantity" placeholder="qty" inputMode="numeric"
        value={lineQty} onChange={lineInput(setLineQty)} />{' '}
      <input data-testid="claim-line-unit" aria-label="Line unit amount" placeholder="unit" inputMode="decimal"
        value={lineUnit} onChange={lineInput(setLineUnit)} />{' '}
      <button type="button" data-testid="claim-line-add" disabled={line.isPending} onClick={addLine}>Add line</button>{' '}
      <span>shared with </span>
      <span data-testid="claim-shares">{(claim.shares ?? []).map((h) => `${h.name} ${h.share}`).join(', ')}</span>{' '}
      <select data-testid="claim-share-select" aria-label="Share with" value={shareWith} onChange={shareInput(setShareWith)}>
        <option value="">Share with…</option>
        {people.map((p) => <option key={p.id} value={String(p.id)}>{p.name}</option>)}
      </select>{' '}
      <input data-testid="claim-share-pct" aria-label="Share percent" placeholder="share %" inputMode="decimal"
        value={sharePct} onChange={shareInput(setSharePct)} />{' '}
      <button type="button" data-testid="claim-share-add" disabled={share.isPending} onClick={addShare}>Share</button>{' '}
      <input
        data-testid="claim-comment-text"
        aria-label="Comment"
        placeholder="comment"
        value={commentText}
        onChange={(e) => { change.reset(); defer.reset(); move.reset(); split.reset(); part.reset(); redate.reset(); setDue.reset(); assign.reset(); inline.reset(); share.reset(); comment.reset(); line.reset(); share.reset(); setEditRefused(false); setCommentText(e.target.value); }}
      />{' '}
      <button type="button" data-testid="claim-comment-add" disabled={comment.isPending} onClick={addComment}>Comment</button>{' '}
      <button type="button" data-testid="claim-open" disabled={change.isPending} onClick={act('open')}>Open</button>{' '}
      <button type="button" data-testid="claim-review" disabled={change.isPending} onClick={act('review')}>Review</button>{' '}
      <input
        type="date"
        data-testid="claim-settle-date"
        aria-label="Settle as of"
        value={settleOn}
        onChange={(e) => { change.reset(); defer.reset(); move.reset(); split.reset(); part.reset(); redate.reset(); setDue.reset(); assign.reset(); inline.reset(); share.reset(); comment.reset(); line.reset(); share.reset(); setEditRefused(false); setSettleOn(e.target.value); }}
      />{' '}
      <button type="button" data-testid="claim-settle" disabled={change.isPending} onClick={act('settle')}>Settle</button>{' '}
      <button type="button" data-testid="claim-approve" disabled={change.isPending} onClick={act('approve')}>Approve</button>{' '}
      <button type="button" data-testid="claim-resettle" disabled={change.isPending} onClick={act('resettle')}>Re-settle</button>{' '}
      <input
        data-testid="claim-reject-reason"
        aria-label="Reason to reject"
        placeholder="reason"
        value={reason}
        onChange={(e) => { change.reset(); setReason(e.target.value); }}
      />{' '}
      <button type="button" data-testid="claim-reject" disabled={change.isPending} onClick={act('reject')}>Reject</button>{' '}
      <input
        type="date"
        data-testid="claim-defer-date"
        aria-label="Defer until"
        value={deferUntil}
        onChange={(e) => { change.reset(); move.reset(); split.reset(); part.reset(); redate.reset(); setDue.reset(); assign.reset(); inline.reset(); share.reset(); comment.reset(); line.reset(); share.reset(); defer.reset(); setEditRefused(false); setDeferUntil(e.target.value); }}
      />{' '}
      <button type="button" data-testid="claim-defer" disabled={defer.isPending} onClick={deferClaim}>Defer</button>{' '}
      <input
        data-testid="claim-split-amount"
        aria-label="Amount to split off"
        placeholder="split amount"
        inputMode="decimal"
        value={splitAmount}
        onChange={(e) => { change.reset(); defer.reset(); move.reset(); split.reset(); part.reset(); redate.reset(); setDue.reset(); assign.reset(); inline.reset(); share.reset(); comment.reset(); line.reset(); share.reset(); setEditRefused(false); setSplitAmount(e.target.value); }}
      />{' '}
      <button type="button" data-testid="claim-split" disabled={split.isPending} onClick={splitClaim}>Split</button>{' '}
      <input
        data-testid="claim-settle-part-amount"
        aria-label="Amount to settle"
        placeholder="settle part"
        inputMode="decimal"
        value={partAmount}
        onChange={(e) => { change.reset(); defer.reset(); move.reset(); split.reset(); part.reset(); redate.reset(); setDue.reset(); assign.reset(); inline.reset(); share.reset(); comment.reset(); line.reset(); share.reset(); setEditRefused(false); setPartAmount(e.target.value); }}
      />{' '}
      <button type="button" data-testid="claim-settle-part" disabled={part.isPending} onClick={settlePart}>Settle part</button>{' '}
      <input
        type="date"
        data-testid="claim-date-new"
        aria-label="New date"
        value={newDate}
        onChange={(e) => { change.reset(); defer.reset(); move.reset(); split.reset(); part.reset(); redate.reset(); setDue.reset(); assign.reset(); inline.reset(); share.reset(); comment.reset(); line.reset(); share.reset(); setEditRefused(false); setNewDate(e.target.value); }}
      />{' '}
      <button type="button" data-testid="claim-redate" disabled={redate.isPending} onClick={redateClaim}>Re-date</button>{' '}
      <input
        type="date"
        data-testid="claim-due-by-new"
        aria-label="New due-by"
        value={newDueBy}
        onChange={(e) => { change.reset(); defer.reset(); move.reset(); split.reset(); part.reset(); redate.reset(); setDue.reset(); assign.reset(); inline.reset(); share.reset(); comment.reset(); line.reset(); share.reset(); setEditRefused(false); setNewDueBy(e.target.value); }}
      />{' '}
      <button type="button" data-testid="claim-set-due-by" disabled={setDue.isPending} onClick={setDueByClaim}>Set due-by</button>{' '}
      <input
        data-testid="claim-review-user"
        aria-label="Assign review to"
        placeholder="reviewer"
        value={reviewUser}
        onChange={(e) => { change.reset(); defer.reset(); move.reset(); split.reset(); part.reset(); redate.reset(); setDue.reset(); assign.reset(); inline.reset(); share.reset(); comment.reset(); line.reset(); share.reset(); setEditRefused(false); setReviewUser(e.target.value); }}
      />{' '}
      <button type="button" data-testid="claim-review-assign" disabled={assign.isPending} onClick={assignReview}>Assign review</button>{' '}
      {voidReasons.length > 0 && (
        <select
          data-testid="claim-void-reason"
          aria-label="Reason to void"
          value={voidReason}
          onChange={(e) => { change.reset(); move.reset(); split.reset(); part.reset(); redate.reset(); setDue.reset(); assign.reset(); inline.reset(); share.reset(); comment.reset(); line.reset(); share.reset(); defer.reset(); setEditRefused(false); setVoidReason(e.target.value); }}
        >
          <option value="">(no reason)</option>
          {voidReasons.map((r) => <option key={r.id} value={r.reason}>{r.reason}</option>)}
        </select>
      )}{' '}
      <button type="button" data-testid="claim-void" disabled={change.isPending} onClick={act('void')}>Void</button>{' '}
      <button type="button" data-testid="claim-delete" disabled={change.isPending} onClick={act('delete')}>Delete</button>{' '}
      <button type="button" data-testid="claim-restore" disabled={change.isPending} onClick={act('restore')}>Restore</button>{' '}
      <select
        data-testid="claim-reassign-to"
        aria-label="Move claim to"
        value={moveTo}
        onChange={(e) => { change.reset(); move.reset(); split.reset(); part.reset(); redate.reset(); setDue.reset(); assign.reset(); inline.reset(); share.reset(); comment.reset(); line.reset(); share.reset(); setEditRefused(false); setMoveTo(e.target.value); }}
      >
        {others.map((p) => <option key={p.id} value={String(p.id)}>{p.name}</option>)}
      </select>{' '}
      <button type="button" data-testid="claim-reassign" disabled={move.isPending || others.length === 0} onClick={reassign}>
        Move
      </button>{' '}
      <input
        data-testid="claim-inline-amount"
        aria-label="New amount"
        placeholder="amount"
        inputMode="decimal"
        value={inlineAmount}
        onChange={(e) => { change.reset(); defer.reset(); move.reset(); split.reset(); part.reset(); redate.reset(); setDue.reset(); assign.reset(); inline.reset(); share.reset(); comment.reset(); line.reset(); share.reset(); setEditRefused(false); setInlineAmount(e.target.value); }}
      />{' '}
      <button type="button" data-testid="claim-inline-save" disabled={inline.isPending} onClick={saveInline}>Save amount</button>{' '}
      {editing ? (
        <button type="button" data-testid="claim-cancel" onClick={() => { change.reset(); move.reset(); split.reset(); part.reset(); redate.reset(); setDue.reset(); assign.reset(); inline.reset(); share.reset(); comment.reset(); line.reset(); share.reset(); defer.reset(); setEditRefused(false); onCancel(); unlock.mutate(); }}>
          Cancel
        </button>
      ) : (
        <button type="button" data-testid="claim-edit" onClick={() => {
          change.reset();
          defer.reset();
          move.reset(); split.reset(); part.reset(); redate.reset(); setDue.reset(); assign.reset(); inline.reset(); share.reset(); comment.reset(); line.reset(); share.reset();
          pressEdit();
        }}>
          Edit
        </button>
      )}
      {(change.isError || share.isError || inline.isError || comment.isError || line.isError || move.isError || defer.isError || split.isError || part.isError || redate.isError || setDue.isError || assign.isError || editRefused) && (
        <span role="alert" data-testid="claim-error">
          {' '}
          {share.isError
            ? (share.error instanceof HttpError && share.error.status === 403
              ? 'Your role is not allowed to share a claim (see the permissions).'
              : 'This share was refused: choose another person than the claim\'s own or one already holding a share, a share above 0.00 with two decimals, the shares totalling at most 100.00; a SETTLED, VOID or DELETED claim cannot be shared.')
            : line.isError
            ? (line.error instanceof HttpError && line.error.status === 403
              ? 'Your role is not allowed to edit a claim (see the permissions).'
              : line.error instanceof HttpError && line.error.status === 423
              ? 'Another user is editing this claim: it is locked until they save or cancel.'
              : line.error instanceof HttpError && line.error.status === 409
              ? 'Only a DRAFT claim, not one dated in a closed period, can take a line.'
              : 'A line needs a label, a whole quantity of at least 1 and a unit amount with at most two decimals.')
            : comment.isError
            ? (comment.error instanceof HttpError && comment.error.status === 403
              ? 'Your role is not allowed to comment on a claim (see the permissions).'
              : comment.error instanceof HttpError && comment.error.status === 422
              ? 'A comment cannot be empty.'
              : 'This comment was refused: the sheet cannot change.')
            : inline.isError
            ? (inline.error instanceof HttpError && inline.error.status === 403
              ? 'Your role is not allowed to edit a claim (see the permissions).'
              : inline.error instanceof HttpError && inline.error.status === 423
              ? 'Another user is editing this claim: it is locked until they save or cancel.'
              : claim.status !== 'DRAFT'
              ? `A ${claim.status} claim cannot be edited: only a DRAFT can. Void it and add a new one.`
              : inline.error instanceof HttpError && inline.error.status === 422 && (claim.lines ?? []).length > 0
              ? 'This claim has lines: its amount is their total and cannot be typed.'
              : 'The amount was refused: it needs at most two decimals, and a negative amount must name the SETTLED claim it corrects; nor can a claim dated in a closed period be edited.')
            : assign.isError
            ? (assign.error instanceof HttpError && assign.error.status === 403
              ? 'Only a steward can assign a claim\'s review.'
              : assign.error instanceof HttpError && assign.error.status === 422
              ? 'A review must be assigned to a user.'
              : `A ${claim.status} claim's review cannot be assigned: only a REVIEW one's can.`)
            : setDue.isError
            ? (setDue.error instanceof HttpError && setDue.error.status === 403
              ? 'Only a steward can set a claim\'s due-by.'
              : 'Only a DRAFT, OPEN or PENDING claim\'s due-by can be set, and not from or to a date in a closed period.')
            : redate.isError
            ? (redate.error instanceof HttpError && redate.error.status === 403
              ? 'Only a steward can re-date a claim.'
              : 'Only an OPEN or PENDING claim can be re-dated, not one dated in a closed period, nor to a date in a closed period or after its person\'s retirement.')
            : part.isError
            ? (part.error instanceof HttpError && part.error.status === 403
              ? 'This part cannot be settled: the user who opened or last edited the claim cannot settle it, nor a role the permissions do not allow to split or settle.'
              : part.error instanceof HttpError && part.error.status === 422
              ? 'This claim\'s due is above the proof threshold on its date: add a proof before part of it is settled.'
              : 'Only an OPEN claim, not deferred nor dated in a closed period, can be part-settled, by an amount above 0.00 and below its own.')
            : split.isError
            ? (split.error instanceof HttpError && split.error.status === 403
              ? 'Your role is not allowed to open a claim, so it cannot split one (see the permissions).'
              : 'Only an OPEN claim, not deferred nor dated in a closed period, can be split, by an amount above 0.00 and below its own.')
            : defer.isError
            ? 'Only an OPEN claim can be deferred, to a date after the sheet\'s today, and not one dated in a closed period.'
            : move.isError
            ? (move.error instanceof HttpError && move.error.status === 403
              ? 'Your role is not allowed to move a claim to another person (see the permissions).'
              : `A ${claim.status} claim cannot move to another person, nor one dated in a closed period.`)
            : editRefused
            ? (editRefusal === 'viewer'
              ? 'Your role is not allowed to edit a claim (see the permissions).'
              : editRefusal === 'locked'
              ? 'Another user is editing this claim: it is locked until they save or cancel.'
              : editRefusal === 'closed'
              ? 'This claim cannot be edited: it is dated in a closed period, or the sheet cannot change.'
              : `A ${claim.status} claim cannot be edited: only a DRAFT can. Void it and add a new one.`)
            : change.error instanceof HttpError && change.error.status === 403
            ? (change.variables === 'settle'
              ? 'The user who opened a claim cannot settle it, nor a role the permissions do not allow to.'
              : change.variables === 'open' || change.variables === 'void'
              ? `Your role is not allowed to ${change.variables} a claim (see the permissions).`
              : change.variables === 'resettle'
              ? 'Only a steward can re-settle a claim.'
              : change.variables === 'review'
              ? 'Only a steward can review a claim.'
              : 'Only a steward or the person\'s approver can approve or reject a pending claim, and not one they opened.')
            : change.variables === 'void' && change.error instanceof HttpError && change.error.status === 422
            ? 'A void needs a reason chosen from the sheet\'s void reasons.'
            : change.variables === 'delete'
            ? 'Only a DRAFT claim can be deleted, and not one dated in a closed period.'
            : change.variables === 'restore'
            ? 'Only a DELETED claim can be restored, and only on the sheet\'s today it was deleted.'
            : change.variables === 'proof'
            ? `A ${claim.status} claim cannot take a proof, nor one dated in a closed period.`
            : change.error instanceof HttpError && change.error.status === 422
            ? 'This claim\'s due is above the proof threshold on its date: add a proof (one of each of the sheet\'s proof kinds, when set) before it is settled or approved.'
            : change.error instanceof HttpError && change.error.status === 400
            ? 'A rejection needs a reason.'
            : change.variables === 'settle' && deferred
            ? `This claim is deferred until ${claim.deferredUntil}: it cannot be settled before then.`
            : `A ${claim.status} claim cannot be changed that way, nor one dated in a closed period.`}
        </span>
      )}
    </li>
  );
}
