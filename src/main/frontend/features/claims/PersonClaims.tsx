import { Fig } from '../locale/locale';
import { useEffect, useRef, useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useSubmitOnce } from '../../api/once';
import { useCurrentUser } from '../session/session';
import { addClaim, addClaimComment, fetchClaimTimeline, addClaimLine, addClaimProof, remindClaim, assignClaimReview, waiveClaim, holdClaim, changeClaimStatus, lockClaimForEdit, unlockClaimForEdit, deferClaim, reassignClaim, shareClaim, redateClaim, setClaimDueBy, splitClaim, settleClaimPart, claimDueCents, claimsKey, isOverdue, isPendingLate, isReviewLate, tagsKey, updateClaim } from './claims';
import { useSheetToday } from '../sheet/sheet';
import type { Claim, ClaimAction, ClaimInput } from './claims';
import { showDue, type Rate } from '../rates/rates';
import { usePeople, type GradeFrom } from '../people/people';
import { periodOf, usePeriods } from '../periods/periods';
import { useVoidReasons } from '../voidreasons/voidreasons';
import { addClaimFromTemplate, useTemplates } from '../templates/templates';
import { allows, policyVersionOn, useActingRole, useFloorCents, useLateTerms, useSettings } from '../settings/settings';

const EMPTY: ClaimInput = { amount: '', date: '', note: '', corrects: '', ref: '', tags: '' };

// A person's claims, shown in their row: one form adds a claim, or, with a claim's editor open,
// saves its changes. The claims are listed newest first, each with its due at the rate in force on
// the claim's date for the person's grade in force on that date (n/a when that grade has none then).
export function PersonClaims({ sheetId, personId, approver = null, claims, rates, grades, selected, onSelect }: {
  sheetId: string; personId: number;
  /** The user who may approve or reject the person's PENDING claims as a steward may (null: none). */
  approver?: string | null;
  claims: Claim[]; rates: Rate[] | undefined; grades: GradeFrom[];
  /** The claims selected for a bulk action, and how one is selected or unselected. */
  selected: ReadonlySet<number>; onSelect: (id: number, on: boolean) => void;
}) {
  const [user] = useCurrentUser();
  const queryClient = useQueryClient();
  const [editingId, setEditingId] = useState<number | undefined>(undefined);
  const [form, setForm] = useState<ClaimInput>(EMPTY);

  const save = useMutation({
    mutationFn: (c: ClaimInput) =>
      editingId !== undefined ? updateClaim(sheetId, editingId, c, user) : addClaim(sheetId, personId, c, user),
    onSuccess: async () => {
      setForm(EMPTY);
      setEditingId(undefined);
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
        queryClient.invalidateQueries({ queryKey: tagsKey(sheetId) }),
      ]);
    },
    // A refused save changes nothing and closes the editor (releasing its lock), so the shared form
    // is back to adding; its error stays shown until the form is changed or submitted again.
    onError: () => {
      const id = editingRef.current;
      if (id === undefined) return;
      setForm(EMPTY);
      setEditingId(undefined);
      void serial(() => unlockClaimForEdit(sheetId, id, user))
        .catch(() => undefined)
        .then(() => queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }));
    },
  });

  const submitOnce = useSubmitOnce();

  // A claim from a template: a DRAFT with the template's amount and note as they are now, dated as
  // a claim with no date and refused by the claim form's rules (its error shows on the claim form).
  const templates = useTemplates(sheetId).data ?? [];
  const [templateName, setTemplateName] = useState('');
  const chosenTemplate = templates.some((t) => t.name === templateName) ? templateName : (templates[0]?.name ?? '');
  const fromTemplate = useMutation({
    mutationFn: (name: string) => addClaimFromTemplate(sheetId, personId, name, user),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
  });
  const submitTemplateOnce = useSubmitOnce();

  const change = (patch: Partial<ClaimInput>) => {
    setForm((f) => ({ ...f, ...patch }));
    save.reset();
    fromTemplate.reset();
  };

  // The editor opens at once with the claim's values as shown, so what is typed while the server
  // takes the lock is kept; a refused lock closes it again (nothing to release).
  // The person's lock and unlock requests are sent one after another, so a cancel followed at once
  // by Edit cannot reach the server in the other order and leave the reopened editor unlocked.
  const lockQueue = useRef<Promise<unknown>>(Promise.resolve());
  const serial = <T,>(run: () => Promise<T>): Promise<T> => {
    const next = lockQueue.current.then(run, run);
    lockQueue.current = next.catch(() => undefined);
    return next;
  };
  // The claim whose lock is asked for and not yet seen in the store: the store's older word that it
  // is unlocked (a cancel's re-read) does not close its editor.
  const lockPending = useRef<number | undefined>(undefined);

  const openEditor = (c: Claim) => {
    save.reset();
    lockPending.current = c.id;
    setForm({ amount: c.amount, date: c.date, note: c.note, corrects: c.corrects ?? '', ref: c.ref ?? '', tags: (c.tags ?? []).join(', ') });
    setEditingId(c.id);
  };

  // The claim the editor is open on now (a refused lock answers after the render that sent it).
  const editingRef = useRef(editingId);
  editingRef.current = editingId;
  const abortEditor = (id: number) => {
    if (editingRef.current !== id) return;
    setForm(EMPTY);
    setEditingId(undefined);
  };

  const cancel = () => {
    const id = editingId;
    save.reset();
    setForm(EMPTY);
    setEditingId(undefined);
    // Cancelling releases the lock the editor holds on the claim.
    if (id !== undefined) {
      void serial(() => unlockClaimForEdit(sheetId, id, user))
        .catch(() => undefined)
        .then(() => queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }));
    }
  };

  // The editor is open on the claim this user holds locked, as the store says: it comes back when
  // the sheet is loaded again, and closes once the lock is gone (the sheet's today changed).
  const locked = claims.find((c) => c.lockedBy === user && c.status === 'DRAFT');
  const lockedId = locked?.id;
  useEffect(() => {
    if (lockedId !== undefined && lockedId !== editingId && locked) {
      save.reset();
      setForm({ amount: locked.amount, date: locked.date, note: locked.note, corrects: locked.corrects ?? '', ref: locked.ref ?? '', tags: (locked.tags ?? []).join(', ') });
      setEditingId(lockedId);
    } else if (lockedId === undefined && editingId !== undefined && !save.isPending
        && lockPending.current !== editingId) {
      save.reset();
      setForm(EMPTY);
      setEditingId(undefined);
    }
    // Only a change in what the store holds locked moves the editor.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [lockedId]);

  return (
    <div data-testid="person-claims">
      <form
        data-testid="claim-form"
        onSubmit={(e) => {
          e.preventDefault();
          // The server refuses a missing amount or one with more than two decimals, and a negative
          // one (a correction) unless it names a SETTLED claim of the person by number.
          // A submit made while one is unanswered is dropped.
          submitOnce(() => {
            save.reset();
            fromTemplate.reset();
            return save.mutateAsync(form);
          });
        }}
      >
        <input
          data-testid="claim-form-amount"
          placeholder="Amount"
          inputMode="decimal"
          value={form.amount}
          onChange={(e) => change({ amount: e.target.value })}
        />{' '}
        <input data-testid="claim-form-date" type="date" value={form.date} onChange={(e) => change({ date: e.target.value })} />{' '}
        <input data-testid="claim-form-note" placeholder="Note" value={form.note} onChange={(e) => change({ note: e.target.value })} />{' '}
        <input
          data-testid="claim-form-corrects"
          placeholder="Corrects claim no."
          inputMode="numeric"
          value={form.corrects}
          onChange={(e) => change({ corrects: e.target.value })}
        />{' '}
        <input data-testid="claim-form-ref" placeholder="Reference" value={form.ref} onChange={(e) => change({ ref: e.target.value })} />{' '}
        <input data-testid="claim-form-tags" placeholder="Tags (comma separated)" value={form.tags} onChange={(e) => change({ tags: e.target.value })} />{' '}
        <button type="submit" data-testid="claim-form-submit" disabled={save.isPending}>
          {editingId !== undefined ? 'Save claim' : 'Add claim'}
        </button>
        <select
          data-testid="claim-template-select"
          value={chosenTemplate}
          onChange={(e) => {
            setTemplateName(e.target.value);
            fromTemplate.reset();
          }}
        >
          {templates.map((t) => (
            <option key={t.id} value={t.name}>{t.name}</option>
          ))}
        </select>{' '}
        <button
          type="button"
          data-testid="claim-template-add"
          disabled={fromTemplate.isPending || chosenTemplate === ''}
          onClick={() => {
            const name = chosenTemplate;
            submitTemplateOnce(() => {
              save.reset();
              fromTemplate.reset();
              return fromTemplate.mutateAsync(name);
            });
          }}
        >
          Add from template
        </button>
        {(save.isError || fromTemplate.isError) && (
          <span data-testid="claim-form-error" role="alert">
            A claim needs an amount with up to two decimals, a due-by (its date plus its terms) outside any closed period, and a date not after the person's retirement date. A negative amount is a correction: it must name the number of a SETTLED claim of this person it corrects. A reference may not be one already used on the sheet (in any case). A claim with lines has their total as its amount.
          </span>
        )}
      </form>
      <ul data-testid="claim-list">
        {claims.map((c) => (
          <ClaimRow
            key={c.id}
            sheetId={sheetId}
            claim={c}
            approver={approver}
            rates={rates}
            grades={grades}
            editing={editingId === c.id}
            selected={selected.has(c.id)}
            onSelect={(on) => onSelect(c.id, on)}
            onEdit={(claim) => openEditor(claim)}
            onEditRefused={() => abortEditor(c.id)}
            onLockSettled={() => {
              if (lockPending.current === c.id) lockPending.current = undefined;
            }}
            serial={serial}
            onCancel={cancel}
          />
        ))}
      </ul>
    </div>
  );
}

const ACTIONS: { action: ClaimAction; label: string }[] = [
  { action: 'open', label: 'Open' },
  { action: 'settle', label: 'Settle' },
  { action: 'void', label: 'Void' },
  { action: 'approve', label: 'Approve' },
  { action: 'review', label: 'Review' },
  { action: 'resettle', label: 'Re-settle' },
  { action: 'delete', label: 'Delete' },
  { action: 'restore', label: 'Restore' },
];

// One claim: its values, its status, and the buttons that move it on. Every button is offered; the
// server refuses a change the claim's status does not allow, and the row shows the error until the
// next action on it.
function ClaimRow({ sheetId, claim: c, approver, rates, grades, editing, selected, onSelect, onEdit, onEditRefused, onLockSettled, serial, onCancel }: {
  sheetId: string; claim: Claim; approver: string | null; rates: Rate[] | undefined; grades: GradeFrom[]; editing: boolean;
  selected: boolean; onSelect: (on: boolean) => void; onEdit: (claim: Claim) => void; onEditRefused: () => void; onCancel: () => void;
  /** Called once the lock request has been answered (and, when taken, the store re-read). */
  onLockSettled: () => void;
  /** Runs a lock or unlock request after the person's earlier ones. */
  serial: <T,>(run: () => Promise<T>) => Promise<T>;
}) {
  const [user] = useCurrentUser();
  const queryClient = useQueryClient();
  const periods = usePeriods(sheetId).data;
  const role = useActingRole(sheetId, user);
  const steward = role === 'steward';
  const perms = useSettings(sheetId).data?.perms;
  const reviewSla = useSettings(sheetId).data?.reviewSla;
  const pendingSla = useSettings(sheetId).data?.pendingSla;
  // The policy version in force on the claim's date.
  const policy = policyVersionOn(useSettings(sheetId).data, c.date);
  // The proof kinds the sheet asks of a claim above the proof threshold that this one lacks.
  const proofKinds = useSettings(sheetId).data?.proofKinds ?? '';
  const missingKinds = proofKinds.split(',').map((k) => k.trim()).filter((k) => k !== '')
    .filter((k) => (k === 'photo' ? c.proofPhotos ?? 0 : c.proofReceipts ?? 0) === 0);
  const lateTerms = useLateTerms(sheetId);
  const due = claimDueCents(c, rates, grades, useFloorCents(sheetId), lateTerms);
  const today = useSheetToday();
  // Why a steward rejects a PENDING claim.
  const [reason, setReason] = useState('');
  // The reason a claim is voided with, chosen from the sheet's list ('' until one is chosen).
  const voidReasons = useVoidReasons(sheetId).data ?? [];
  const [voidReason, setVoidReason] = useState('');
  // The date a claim is settled as of ('' settles it as of the sheet's today).
  const [settleOn, setSettleOn] = useState('');
  // Pressing Edit asks the server to lock the claim for this user's editor; it refuses a claim that
  // is not a draft, one due by a day in a closed period, one another user is editing, and a viewer, and the
  // row shows the error until the next action on it.
  const lock = useMutation({
    mutationFn: () => serial(() => lockClaimForEdit(sheetId, c.id, user)),
    onError: () => onEditRefused(),
    onSettled: () => onLockSettled(),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
    },
  });
  // A refusal the screen already knows of shows at once, without asking the server.
  const [editKnownRefused, setEditKnownRefused] = useState(false);
  const editRefused = lock.isError || editKnownRefused;
  const status = useMutation({
    mutationFn: (action: ClaimAction) => changeClaimStatus(sheetId, c.id, action, user,
      action === 'void' ? voidReason : action === 'settle' ? settleOn : reason),
    onSuccess: async (_saved, action) => {
      if (action === 'reject') setReason('');
      if (action === 'settle') setSettleOn('');
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
    },
  });
  // The person a steward moves the claim to ('' until one is chosen).
  const people = usePeople(sheetId).data ?? [];
  const [moveTo, setMoveTo] = useState('');
  const reassign = useMutation({
    mutationFn: (personId: number) => reassignClaim(sheetId, c.id, personId, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
    },
  });
  // The person the claim is shared with ('' until one is chosen) and their share percent.
  const [shareWith, setShareWith] = useState('');
  const [sharePct, setSharePct] = useState('');
  const share = useMutation({
    mutationFn: () => shareClaim(sheetId, c.id, shareWith === '' ? -1 : Number(shareWith), sharePct, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
    },
  });
  const nameOf = new Map(people.map((p) => [p.id, p.name]));
  // The date an OPEN claim is deferred until.
  const [deferUntil, setDeferUntil] = useState('');
  const defer = useMutation({
    mutationFn: (until: string) => deferClaim(sheetId, c.id, until, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
    },
  });
  // The new date a steward re-dates an OPEN or PENDING claim to.
  const [newDate, setNewDate] = useState('');
  const redate = useMutation({
    mutationFn: (date: string) => redateClaim(sheetId, c.id, date, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
    },
  });
  // The due-by a steward sets a DRAFT, OPEN or PENDING claim to directly.
  const [newDueBy, setNewDueBy] = useState('');
  const dueBy = useMutation({
    mutationFn: (date: string) => setClaimDueBy(sheetId, c.id, date, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
    },
  });
  // The amount split off an OPEN claim into a new one.
  const [splitAmount, setSplitAmount] = useState('');
  const split = useMutation({
    mutationFn: (amount: string) => splitClaim(sheetId, c.id, amount, user),
    onSuccess: async () => {
      setSplitAmount('');
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
    },
  });
  // The amount split off an OPEN claim and settled at once.
  const [partAmount, setPartAmount] = useState('');
  const settlePart = useMutation({
    mutationFn: (amount: string) => settleClaimPart(sheetId, c.id, amount, user),
    onSuccess: async () => {
      setPartAmount('');
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
    },
  });
  // Raising the proofs count by one, of the kind chosen ('' : none chosen, a receipt).
  const [proofKind, setProofKind] = useState('');
  const proof = useMutation({
    mutationFn: (kind: string) => addClaimProof(sheetId, c.id, kind, user),
    onSuccess: async () => {
      setProofKind('');
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
    },
  });
  // Writing a reminder (once per sheet's today, for an OPEN or PENDING claim).
  const remind = useMutation({
    mutationFn: () => remindClaim(sheetId, c.id, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
    },
  });
  // The user a steward assigns a REVIEW claim's review to.
  const [reviewUser, setReviewUser] = useState('');
  const assignReview = useMutation({
    mutationFn: (assignee: string) => assignClaimReview(sheetId, c.id, assignee, user),
    onSuccess: async () => {
      setReviewUser('');
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
    },
  });
  // A steward waiving the claim's late charge (an OPEN or PENDING claim, once).
  const waive = useMutation({
    mutationFn: () => waiveClaim(sheetId, c.id, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
    },
  });
  // Holding an OPEN or PENDING claim, or releasing a held one.
  const hold = useMutation({
    mutationFn: () => holdClaim(sheetId, c.id, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
    },
  });
  // The claim's timeline: the audit lines about it, newest first, re-read on every press. It
  // writes nothing.
  const timeline = useMutation({ mutationFn: () => fetchClaimTimeline(sheetId, c.id, user) });
  // A comment on the claim (by the user, on the sheet's today).
  const [commentText, setCommentText] = useState('');
  const comment = useMutation({
    mutationFn: (text: string) => addClaimComment(sheetId, c.id, text, user),
    onSuccess: async () => {
      setCommentText('');
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
    },
  });
  // A line added to a DRAFT claim (its amount becomes the total of its lines).
  const [lineLabel, setLineLabel] = useState('');
  const [lineQty, setLineQty] = useState('');
  const [lineUnit, setLineUnit] = useState('');
  const line = useMutation({
    mutationFn: () => addClaimLine(sheetId, c.id, { label: lineLabel, qty: lineQty, unit: lineUnit }, user),
    onSuccess: async () => {
      setLineLabel('');
      setLineQty('');
      setLineUnit('');
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
    },
  });
  // The row's own amount entry: saves a draft's new amount with its date, note and correction as
  // they are, through the same edit the claim form makes (and so under the same rules).
  const [inlineAmount, setInlineAmount] = useState('');
  const inline = useMutation({
    mutationFn: (amount: string) =>
      updateClaim(sheetId, c.id, { amount, date: c.date, note: c.note ?? '', corrects: c.corrects ?? '', ref: c.ref ?? '', tags: (c.tags ?? []).join(',') }, user),
    onSuccess: async () => {
      setInlineAmount('');
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
    },
  });
  // Every action on the row clears the error the last one left.
  const resetAll = () => {
    inline.reset();
    status.reset();
    remind.reset();
    waive.reset();
    assignReview.reset();
    hold.reset();
    comment.reset();
    line.reset();
    proof.reset();
    reassign.reset();
    share.reset();
    defer.reset();
    redate.reset();
    dueBy.reset();
    split.reset();
    settlePart.reset();
    lock.reset();
    setEditKnownRefused(false);
  };

  return (
    <li data-testid={`claim-row-${c.id}`}>
      <input
        type="checkbox"
        data-testid="claim-select"
        aria-label="Select claim"
        checked={selected}
        onChange={(e) => onSelect(e.target.checked)}
      />{' '}
      <span data-testid="claim-amount"><Fig v={c.amount} /></span>{' '}
      <span data-testid="claim-date">{c.date}</span>{' '}
      <span data-testid="claim-note" style={{ whiteSpace: 'pre' }}>{c.note}</span>{' '}
      <span data-testid="claim-due"><Fig v={showDue(due)} /></span>{' '}
      <span>policy v<span data-testid="claim-policy">{policy}</span></span>{' '}
      <span data-testid="claim-due-by">{c.dueBy}</span>{' '}
      <span data-testid="claim-overdue">{isOverdue(c, grades, lateTerms) ? 'yes' : 'no'}</span>{' '}
      <span data-testid="claim-period">{periodOf(periods, c.dueBy)?.name ?? ''}</span>{' '}
      <span data-testid="claim-late-entry">{c.lateEntry ? 'yes' : 'no'}</span>{' '}
      <span data-testid="claim-deferred">{c.deferred ? 'yes' : 'no'}</span>{' '}
      <span data-testid="claim-deferred-until">{c.deferredUntil ?? ''}</span>{' '}
      <span data-testid="claim-stated">{c.stated ? 'yes' : 'no'}</span>{' '}
      <span data-testid="claim-status">{c.status}</span>{' '}
      review by <span data-testid="claim-review-assigned">{c.reviewAssignee ?? ''}</span>{' '}
      <span data-testid="claim-review-late">{isReviewLate(c, reviewSla, today) ? 'yes' : 'no'}</span>{' '}
      <span data-testid="claim-pending-late">{isPendingLate(c, pendingSla, today) ? 'yes' : 'no'}</span>{' '}
      <span data-testid="claim-batch">{c.settleBatch ?? ''}</span>{' '}
      <span data-testid="claim-number">{c.number ?? ''}</span>{' '}
      <span data-testid="claim-opened-by">{c.openedBy ?? ''}</span>{' '}
      <span data-testid="claim-corrects">{c.corrects ?? ''}</span>{' '}
      <span data-testid="claim-ref">{c.ref ?? ''}</span>{' '}
      <span data-testid="claim-tags">{(c.tags ?? []).join(', ')}</span>{' '}
      <span data-testid="claim-proofs">{c.proofs ?? 0}</span>{' '}
      (receipts <span data-testid="claim-proofs-receipt">{c.proofReceipts ?? (c.proofs ?? 0) - (c.proofPhotos ?? 0)}</span>,{' '}
      photos <span data-testid="claim-proofs-photo">{c.proofPhotos ?? 0}</span>){' '}
      <span data-testid="claim-split-from">{c.splitFrom ?? ''}</span>{' '}
      <span data-testid="claim-reminded">{c.reminded ?? ''}</span>{' '}
      <span data-testid="claim-waived">{c.waived ? 'yes' : 'no'}</span>{' '}
      shared with <span data-testid="claim-shares">{(c.shares ?? []).map((s) => `${nameOf.get(s.personId) ?? ''} ${s.share}`).join(', ')}</span>{' '}
      held <span data-testid="claim-held">{c.held ? 'yes' : 'no'}</span>{' '}
      <ol data-testid="claim-log">
        {(c.log ?? []).map((line, i) => (
          <li key={i} data-testid="claim-log-line">{line}</li>
        ))}
      </ol>{' '}
      <button
        type="button"
        data-testid="claim-timeline"
        disabled={timeline.isPending}
        onClick={() => {
          timeline.reset();
          timeline.mutate();
        }}
      >
        Timeline
      </button>
      {timeline.isError && (
        <span data-testid="claim-timeline-error" role="alert">The timeline could not be read.</span>
      )}
      <ol data-testid="claim-timeline-lines">
        {(timeline.data ?? []).map((line, i) => (
          <li key={i} data-testid="claim-timeline-line">{line}</li>
        ))}
      </ol>{' '}
      <ol data-testid="claim-comments">
        {(c.comments ?? []).map((line, i) => (
          <li key={i} data-testid="claim-comments-line" style={{ whiteSpace: 'pre' }}>{line}</li>
        ))}
      </ol>{' '}
      <ol data-testid="claim-lines">
        {(c.lines ?? []).map((text, i) => (
          <li key={i} data-testid="claim-lines-line" style={{ whiteSpace: 'pre' }}>{text}</li>
        ))}
      </ol>{' '}
      <input
        data-testid="claim-line-label"
        aria-label="Line label"
        placeholder="Label"
        value={lineLabel}
        onChange={(e) => {
          setLineLabel(e.target.value);
          line.reset();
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
          line.reset();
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
          line.reset();
        }}
      />{' '}
      <button
        type="button"
        data-testid="claim-line-add"
        disabled={line.isPending}
        onClick={() => {
          resetAll();
          line.mutate();
        }}
      >
        Add line
      </button>{' '}
      <input
        data-testid="claim-comment-text"
        aria-label="Comment"
        placeholder="Comment"
        value={commentText}
        onChange={(e) => {
          setCommentText(e.target.value);
          comment.reset();
        }}
      />{' '}
      <button
        type="button"
        data-testid="claim-comment-add"
        disabled={comment.isPending}
        onClick={() => {
          resetAll();
          comment.mutate(commentText);
        }}
      >
        Comment
      </button>{' '}
      <button
        type="button"
        data-testid="claim-edit"
        disabled={lock.isPending}
        onClick={() => {
          resetAll();
          if (role === 'viewer' || c.status !== 'DRAFT' || periodOf(periods, c.dueBy)?.closed
              || (c.lockedBy != null && c.lockedBy !== user)) {
            setEditKnownRefused(true);
            return;
          }
          onEdit(c);
          lock.mutate();
        }}
      >
        Edit
      </button>{' '}
      <input
        data-testid="claim-inline-amount"
        aria-label="Claim amount"
        inputMode="decimal"
        size={8}
        value={inlineAmount}
        onChange={(e) => {
          inline.reset();
          setInlineAmount(e.target.value);
        }}
      />
      <button
        type="button"
        data-testid="claim-inline-save"
        disabled={inline.isPending}
        onClick={() => {
          resetAll();
          inline.mutate(inlineAmount);
        }}
      >
        Save amount
      </button>
      {editing && (
        <button type="button" data-testid="claim-cancel" onClick={onCancel}>
          Cancel
        </button>
      )}{' '}
      {ACTIONS.map(({ action, label }) => (
        <button
          key={action}
          type="button"
          data-testid={`claim-${action}`}
          disabled={status.isPending}
          onClick={() => {
            resetAll();
            status.mutate(action);
          }}
        >
          {label}
        </button>
      ))}{' '}
      <input
        type="date"
        data-testid="claim-settle-date"
        aria-label="Settle as of"
        value={settleOn}
        onChange={(e) => {
          setSettleOn(e.target.value);
          status.reset();
        }}
      />{' '}
      {voidReasons.length > 0 && (
        <>
          <select
            data-testid="claim-void-reason"
            aria-label="Reason to void"
            value={voidReason}
            onChange={(e) => {
              setVoidReason(e.target.value);
              status.reset();
            }}
          >
            <option value="">Void reason…</option>
            {voidReasons.map((r) => (
              <option key={r.id} value={r.reason}>{r.reason}</option>
            ))}
          </select>{' '}
        </>
      )}
      <input
        type="text"
        data-testid="claim-reject-reason"
        aria-label="Reason to reject"
        placeholder="Reason"
        value={reason}
        onChange={(e) => {
          setReason(e.target.value);
          status.reset();
        }}
      />{' '}
      <button
        type="button"
        data-testid="claim-reject"
        disabled={status.isPending}
        onClick={() => {
          resetAll();
          status.mutate('reject');
        }}
      >
        Reject
      </button>{' '}
      <select
        data-testid="claim-reassign-to"
        aria-label="Move claim to"
        value={moveTo}
        onChange={(e) => {
          setMoveTo(e.target.value);
          reassign.reset();
        }}
      >
        <option value="">Move to…</option>
        {people.map((p) => (
          <option key={p.id} value={String(p.id)}>{p.name}</option>
        ))}
      </select>{' '}
      <button
        type="button"
        data-testid="claim-reassign"
        disabled={reassign.isPending}
        onClick={() => {
          resetAll();
          // The server refuses a move with no person chosen, as it does any other it does not allow.
          reassign.mutate(moveTo === '' ? -1 : Number(moveTo));
        }}
      >
        Move
      </button>{' '}
      <select
        data-testid="claim-share-select"
        aria-label="Share claim with"
        value={shareWith}
        onChange={(e) => {
          setShareWith(e.target.value);
          share.reset();
        }}
      >
        <option value="">Share with…</option>
        {people.map((p) => (
          <option key={p.id} value={String(p.id)}>{p.name}</option>
        ))}
      </select>{' '}
      <input
        data-testid="claim-share-pct"
        aria-label="Share percent"
        placeholder="Share %"
        value={sharePct}
        onChange={(e) => {
          setSharePct(e.target.value);
          share.reset();
        }}
      />{' '}
      <button
        type="button"
        data-testid="claim-share-add"
        disabled={share.isPending}
        onClick={() => {
          resetAll();
          share.mutate();
        }}
      >
        Share
      </button>{' '}
      <select
        data-testid="claim-proof-kind"
        aria-label="Proof kind"
        value={proofKind}
        onChange={(e) => {
          setProofKind(e.target.value);
          proof.reset();
        }}
      >
        <option value="">(receipt)</option>
        <option value="receipt">receipt</option>
        <option value="photo">photo</option>
      </select>{' '}
      <button
        type="button"
        data-testid="claim-proof"
        disabled={proof.isPending}
        onClick={() => {
          resetAll();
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
          resetAll();
          remind.mutate();
        }}
      >
        Remind
      </button>{' '}
      <input
        data-testid="claim-review-user"
        aria-label="Assign review to"
        value={reviewUser}
        onChange={(e) => {
          setReviewUser(e.target.value);
          assignReview.reset();
        }}
      />{' '}
      <button
        type="button"
        data-testid="claim-review-assign"
        disabled={assignReview.isPending}
        onClick={() => {
          resetAll();
          assignReview.mutate(reviewUser);
        }}
      >
        Assign review
      </button>{' '}
      <button
        type="button"
        data-testid="claim-waive"
        disabled={waive.isPending}
        onClick={() => {
          resetAll();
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
          resetAll();
          hold.mutate();
        }}
      >
        {c.held ? 'Release' : 'Hold'}
      </button>{' '}
      <input
        type="date"
        data-testid="claim-defer-date"
        aria-label="Defer until"
        value={deferUntil}
        onChange={(e) => {
          setDeferUntil(e.target.value);
          defer.reset();
        }}
      />{' '}
      <button
        type="button"
        data-testid="claim-defer"
        disabled={defer.isPending}
        onClick={() => {
          resetAll();
          defer.mutate(deferUntil);
        }}
      >
        Defer
      </button>{' '}
      <input
        type="date"
        data-testid="claim-date-new"
        aria-label="New date"
        value={newDate}
        onChange={(e) => {
          setNewDate(e.target.value);
          redate.reset();
        }}
      />{' '}
      <button
        type="button"
        data-testid="claim-redate"
        disabled={redate.isPending}
        onClick={() => {
          resetAll();
          redate.mutate(newDate);
        }}
      >
        Re-date
      </button>{' '}
      <input
        type="date"
        data-testid="claim-due-by-new"
        aria-label="New due-by"
        value={newDueBy}
        onChange={(e) => {
          setNewDueBy(e.target.value);
          dueBy.reset();
        }}
      />{' '}
      <button
        type="button"
        data-testid="claim-set-due-by"
        disabled={dueBy.isPending}
        onClick={() => {
          resetAll();
          dueBy.mutate(newDueBy);
        }}
      >
        Set due-by
      </button>{' '}
      <input
        data-testid="claim-split-amount"
        aria-label="Amount to split off"
        placeholder="Split amount"
        inputMode="decimal"
        value={splitAmount}
        onChange={(e) => {
          setSplitAmount(e.target.value);
          split.reset();
        }}
      />{' '}
      <button
        type="button"
        data-testid="claim-split"
        disabled={split.isPending}
        onClick={() => {
          resetAll();
          split.mutate(splitAmount);
        }}
      >
        Split
      </button>{' '}
      <input
        data-testid="claim-settle-part-amount"
        aria-label="Amount to settle"
        placeholder="Settle part"
        inputMode="decimal"
        value={partAmount}
        onChange={(e) => {
          setPartAmount(e.target.value);
          settlePart.reset();
        }}
      />{' '}
      <button
        type="button"
        data-testid="claim-settle-part"
        disabled={settlePart.isPending}
        onClick={() => {
          resetAll();
          settlePart.mutate(partAmount);
        }}
      >
        Settle part
      </button>
      {(status.isError || reassign.isError || share.isError || defer.isError || redate.isError || dueBy.isError || proof.isError || remind.isError || waive.isError || assignReview.isError || hold.isError || comment.isError || line.isError || split.isError || settlePart.isError || editRefused || inline.isError) && (
        <span data-testid="claim-error" role="alert">
          {inline.isError
            ? role === 'viewer'
              ? 'A viewer may change nothing.'
              : c.status !== 'DRAFT'
              ? `Only a DRAFT claim can be edited; void this ${c.status} claim and add a new one.`
              : periodOf(periods, c.dueBy)?.closed
              ? 'A claim due by a day in a closed period cannot be edited.'
              : c.lockedBy != null && c.lockedBy !== user
              ? `This claim is being edited by ${c.lockedBy}; try again once they save or cancel.`
              : (c.lines ?? []).length > 0
              ? `A claim with lines has their total (${c.amount}) as its amount.`
              : 'The amount must be a number of at least 0.00 with at most two decimals (a negative amount only as a correction).'
            : settlePart.isError
            ? c.status !== 'OPEN' || c.deferred
              ? `Only an OPEN claim that is not deferred can be part-settled; this one is ${c.deferred ? 'deferred' : c.status}.`
              : c.openedBy === user || c.editedBy === user
              ? 'The user who opened or last edited a claim cannot settle any part of it.'
              : 'This part could not be settled: the amount must be more than 0.00 and less than the claim\'s amount, and the claim may need a proof, or your role may not open or settle a claim.'
            : split.isError
            ? periodOf(periods, c.dueBy)?.closed
              ? 'A claim due by a day in a closed period cannot be split.'
              : !allows(perms, 'open', role)
              ? `A ${role} may not open a claim, so may not split one.`
              : c.status !== 'OPEN' || c.deferred
              ? `Only an OPEN claim that is not deferred can be split; this one is ${c.deferred ? 'deferred' : c.status}.`
              : `The amount split off must be more than 0.00 and less than the claim's amount (${c.amount}).`
            : line.isError
            ? role === 'viewer'
              ? 'A viewer may change nothing.'
              : c.status !== 'DRAFT'
              ? `Only a DRAFT claim takes lines; this one is ${c.status}.`
              : periodOf(periods, c.dueBy)?.closed
              ? 'A claim due by a day in a closed period takes no line.'
              : c.lockedBy != null && c.lockedBy !== user
              ? `This claim is being edited by ${c.lockedBy}; try again once they save or cancel.`
              : 'A line needs a label, a whole quantity of at least 1 and a unit amount of at least 0.00 with at most two decimals.'
            : comment.isError
            ? role === 'viewer'
              ? 'A viewer may change nothing.'
              : commentText.trim() === ''
              ? 'A comment cannot be empty.'
              : 'This comment could not be added.'
            : remind.isError
            ? role === 'viewer'
              ? 'A viewer may change nothing.'
              : c.status !== 'OPEN' && c.status !== 'PENDING'
              ? `Only an OPEN or PENDING claim can be reminded; this one is ${c.status}.`
              : `This claim was already reminded on ${c.reminded ?? 'the sheet\'s today'}.`
            : hold.isError
            ? role === 'viewer'
              ? 'A viewer may change nothing.'
              : c.status !== 'OPEN' && c.status !== 'PENDING'
              ? `Only an OPEN or PENDING claim can be held or released; this one is ${c.status}.`
              : c.held
              ? 'This claim could not be released.'
              : 'This claim could not be held.'
            : assignReview.isError
            ? !steward
              ? 'Only a steward can assign a review.'
              : c.status !== 'REVIEW'
              ? `Only a REVIEW claim's review can be assigned; this one is ${c.status}.`
              : 'A review is assigned to a user: enter one.'
            : waive.isError
            ? !steward
              ? 'Only a steward can waive a late charge.'
              : c.status !== 'OPEN' && c.status !== 'PENDING'
              ? `Only an OPEN or PENDING claim's late charge can be waived; this one is ${c.status}.`
              : c.waived
              ? "This claim's late charge is already waived."
              : "This claim's late charge could not be waived."
            : proof.isError
            ? periodOf(periods, c.dueBy)?.closed
              ? 'A claim due by a day in a closed period takes no proof.'
              : `A ${c.status} claim takes no proof.`
            : redate.isError
            ? !steward
              ? 'Only a steward can re-date a claim.'
              : c.status !== 'OPEN' && c.status !== 'PENDING'
              ? `Only an OPEN or PENDING claim can be re-dated; this one is ${c.status}.`
              : periodOf(periods, c.dueBy)?.closed
              ? 'A claim due by a day in a closed period cannot be re-dated.'
              : 'The new date cannot be after the person\'s retirement.'
            : dueBy.isError
            ? !steward
              ? "Only a steward can set a claim's due-by."
              : c.status !== 'DRAFT' && c.status !== 'OPEN' && c.status !== 'PENDING'
              ? `Only a DRAFT, OPEN or PENDING claim's due-by can be set; this one is ${c.status}.`
              : newDueBy.trim() === ''
              ? 'Enter the new due-by.'
              : 'A due-by in a closed period cannot be set or changed.'
            : defer.isError
            ? periodOf(periods, c.dueBy)?.closed
              ? 'A claim due by a day in a closed period cannot be deferred.'
              : `Only an OPEN claim can be deferred, to a date after the sheet's today.`
            : share.isError
            ? c.status === 'SETTLED' || c.status === 'VOID' || c.status === 'DELETED'
              ? `A ${c.status} claim cannot be shared.`
              : 'A claim is shared with another person not already holding a share, for more than 0.00 percent with at most two decimals, the shares totalling at most 100.00.'
            : reassign.isError
            ? !allows(perms, 'reassign', role)
              ? `A ${role} may not move a claim to another person.`
              : `Only a DRAFT, OPEN or PENDING claim can move, to another person not retired before its date, outside any closed period; a correction cannot move.`
            : editRefused
            ? role === 'viewer'
              ? 'A viewer may change nothing.'
              : c.status !== 'DRAFT'
              ? `Only a DRAFT claim can be edited; void this ${c.status} claim and add a new one.`
              : periodOf(periods, c.dueBy)?.closed
              ? 'A claim due by a day in a closed period cannot be edited.'
              : `This claim is being edited by ${c.lockedBy && c.lockedBy !== user ? c.lockedBy : 'another user'}; try again once they save or cancel.`
            : periodOf(periods, c.dueBy)?.closed
            ? 'A claim due by a day in a closed period cannot be changed.'
            : status.variables === 'delete'
              ? `Only a DRAFT claim can be deleted; this one is ${c.status}.`
            : status.variables === 'review'
              ? c.status !== 'REVIEW'
                ? `Only a claim in REVIEW can be reviewed; this one is ${c.status}.`
                : !steward
                ? 'Only a steward can review a claim.'
                : 'This claim could not be reviewed.'
            : status.variables === 'restore'
              ? c.status === 'DELETED'
                ? 'A deleted claim can be restored only on the sheet\'s today it was deleted.'
                : `Only a DELETED claim can be restored; this one is ${c.status}.`
            : (status.variables === 'open' || status.variables === 'settle' || status.variables === 'void')
                && !allows(perms, status.variables, role)
              ? `A ${role} may not ${status.variables} a claim.`
            : status.variables === 'settle' && settleOn !== '' && today !== '' && settleOn > today
              ? `A claim cannot be settled as of a date after the sheet's today (${today}).`
            : status.variables === 'settle' && c.status === 'REVIEW'
              ? 'A claim in REVIEW cannot be settled until a steward reviews it.'
              : status.variables === 'settle' && c.deferred
              ? `A deferred claim cannot be settled until ${c.deferredUntil}.`
              : status.variables === 'settle' && c.status === 'OPEN' && c.openedBy === user
              ? 'The user who opened a claim cannot settle it.'
              : status.variables === 'settle' && c.status === 'OPEN' && c.editedBy === user
              ? 'The user who last edited a claim cannot settle it.'
              : status.variables === 'settle' && c.status === 'OPEN' && (c.proofs ?? 0) === 0
              ? 'A claim whose due is above the proof threshold needs a proof before it is settled.'
              : status.variables === 'settle' && c.status === 'OPEN' && missingKinds.length > 0
              ? `A claim whose due is above the proof threshold needs a ${missingKinds.join(' and a ')} proof before it is settled.`
              : status.variables === 'open' && c.status === 'DRAFT' && (c.note ?? '').trim() === ''
              ? 'A claim whose due is above the note threshold needs a note before it is opened.'
              : status.variables === 'void' && voidReasons.length > 0
                  && !voidReasons.some((r) => r.reason === voidReason) && c.status !== 'VOID'
              ? 'A void needs a reason chosen from the sheet\'s list.'
              : status.variables === 'void' && c.status === 'SETTLED'
              ? steward
                ? 'A SETTLED claim can be voided only within 7 days of its settlement.'
                : 'Only a steward can void a SETTLED claim.'
              : status.variables === 'resettle' && c.status === 'SETTLED' && !steward
              ? 'Only a steward can re-settle a SETTLED claim.'
              : (status.variables === 'approve' || status.variables === 'reject') && c.status === 'PENDING' && !steward && approver !== user
              ? `Only a steward or the person's approver can ${status.variables} a PENDING claim.`
              : status.variables === 'approve' && c.status === 'PENDING' && c.openedBy === user
              ? 'The user who opened a claim cannot approve it.'
              : status.variables === 'approve' && c.status === 'PENDING' && c.editedBy === user
              ? 'The user who last edited a claim cannot approve it.'
              : status.variables === 'approve' && c.status === 'PENDING' && (c.proofs ?? 0) === 0
              ? 'A claim whose due is above the proof threshold needs a proof before it is approved.'
              : status.variables === 'approve' && c.status === 'PENDING' && missingKinds.length > 0
              ? `A claim whose due is above the proof threshold needs a ${missingKinds.join(' and a ')} proof before it is approved.`
              : status.variables === 'reject' && c.status === 'PENDING'
              ? 'A rejection needs a reason.'
              : status.variables === 'settle' && settleOn !== '' && (c.status === 'OPEN' || c.status === 'PENDING')
              ? `This claim cannot be settled as of ${settleOn}: it did not exist then.`
              : `A ${c.status} claim cannot be changed that way.`}
        </span>
      )}
    </li>
  );
}
