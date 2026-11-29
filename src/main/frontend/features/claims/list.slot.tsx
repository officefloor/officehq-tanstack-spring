import { getPreview } from '../../api/preview';
import { useEffect, useRef, useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { HttpError, postJson, putJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { PeopleHead, PersonCells } from '../../slots/defs/personRow';
import { ClaimCells } from '../../slots/defs/claimRow';
import { CLAIM_AMOUNT, claimsKey, tagsKey, useClaims, useVoidReasons, type Claim } from './claims';
import { gradesOf, usePeople } from '../people/people';
import { NA, claimDue, format, useRates } from '../rates/rates';
import { useSession } from '../session/session';
import { isPendingLate, isReviewLate, useDelegations, useFloor, useLate, usePendingSla, useProofKinds, useReviewSla, useRoles } from '../settings/settings';
import { useSheetToday } from '../sheet/today';
import { periodOf, usePeriods } from '../periods/periods';
import { useTemplates } from './templates';
import { useFigures } from '../locale/locale';

type StatusAction = 'open' | 'settle' | 'void' | 'approve' | 'review' | 'reject' | 'reassign' | 'resettle' | 'defer' | 'proof' | 'split' | 'settle-part' | 'redate' | 'due-by' | 'remind' | 'comment' | 'line' | 'delete' | 'restore' | 'waive' | 'hold' | 'share' | 'assign-review';
const STATUS_ACTIONS: { action: StatusAction; label: string }[] = [
  { action: 'open', label: 'Open' },
  { action: 'settle', label: 'Settle' },
  { action: 'void', label: 'Void' },
  { action: 'approve', label: 'Approve' },
  { action: 'review', label: 'Review' },
  { action: 'resettle', label: 'Re-settle' },
  { action: 'delete', label: 'Delete' },
  { action: 'restore', label: 'Restore' },
];
const DONE: Record<StatusAction, string> = {
  open: 'opened', settle: 'settled', void: 'voided', approve: 'approved', review: 'reviewed', reject: 'rejected', reassign: 'moved', resettle: 're-settled', defer: 'deferred', proof: 'given a proof', split: 'split', 'settle-part': 'part-settled', redate: 're-dated', 'due-by': 'given a due-by', remind: 'reminded', comment: 'commented', line: 'given a line', delete: 'deleted', restore: 'restored', waive: 'waived', hold: 'held or released', share: 'shared', 'assign-review': 'assigned for review',
};

type Fields = { amount: string; date: string; note: string; corrects: string; ref: string; tags: string };
const EMPTY: Fields = { amount: '', date: '', note: '', corrects: '', ref: '', tags: '' };

function ClaimsHead() {
  return <th>Claims</th>;
}

// A person's claims, newest first, and the one form that adds a claim or — with a claim's editor
// open — saves that claim. Opening the editor fills the form with the claim's values; a blank
// date takes the sheet's today.
function PersonClaims({ sheet, personId }: { sheet: string; personId: number }) {
  const fig = useFigures();
  const qc = useQueryClient();
  const claims = useClaims(sheet);
  const mine = (claims.data ?? []).filter((c) => c.personId === personId);
  // Which claim is being edited, and the form's fields: set in the same click that opens the
  // editor, so the form is filled before anything is typed into it.
  const [editingId, setEditingId] = useState<number | undefined>(undefined);
  const [fields, setFields] = useState<Fields>(EMPTY);
  const editing = mine.find((c) => c.id === editingId);
  // Only a DRAFT, not due inside a closed period, can be edited, and only by a user who may change
  // the sheet, while no one else has its editor open (its lock): pressing Edit on any other claim is
  // refused with that claim's error, until the next action on it. (An OPEN claim is changed by voiding
  // it and adding anew.)
  const [editRefused, setEditRefused] = useState<{ id: number; message: string } | undefined>(undefined);
  // The reason typed for rejecting each PENDING claim, by claim id.
  const [reasons, setReasons] = useState<Record<number, string>>({});
  // The void reason chosen for each claim, by claim id ('' while none is chosen).
  const [voidWhy, setVoidWhy] = useState<Record<number, string>>({});
  const voidReasons = useVoidReasons(sheet);
  // The person chosen to move each claim to, by claim id (a person's id, '' while none is chosen).
  const [moveTo, setMoveTo] = useState<Record<number, string>>({});
  // The date typed for deferring each claim, by claim id.
  const [deferTo, setDeferTo] = useState<Record<number, string>>({});
  // The new date typed for re-dating each claim, by claim id.
  const [redateTo, setRedateTo] = useState<Record<number, string>>({});
  // The due-by typed for setting each claim's due-by directly, by claim id.
  const [dueByTo, setDueByTo] = useState<Record<number, string>>({});
  // The person chosen to share each claim with (a person's id, '' while none is chosen) and the share typed, by claim id.
  const [shareWith, setShareWith] = useState<Record<number, string>>({});
  const [sharePct, setSharePct] = useState<Record<number, string>>({});
  // The user typed to assign each REVIEW claim's review to, by claim id.
  const [reviewUser, setReviewUser] = useState<Record<number, string>>({});
  // The amount typed for splitting off each claim, by claim id.
  const [splitOff, setSplitOff] = useState<Record<number, string>>({});
  // The date typed for settling each claim as of (blank: now), by claim id.
  const [settleOn, setSettleOn] = useState<Record<number, string>>({});
  // The amount typed for settling part of each claim, by claim id.
  const [settlePartOf, setSettlePartOf] = useState<Record<number, string>>({});
  // The kind chosen for each claim's next proof, by claim id ('' while none is chosen: a receipt).
  const [proofKind, setProofKind] = useState<Record<number, string>>({});
  // The comment typed for each claim, by claim id.
  const [commentText, setCommentText] = useState<Record<number, string>>({});
  // The line typed for each DRAFT claim (its label, quantity and unit amount), by claim id.
  type LineFields = { label: string; qty: string; unit: string };
  const [lineFor, setLineFor] = useState<Record<number, LineFields>>({});
  const lineOf = (id: number): LineFields => lineFor[id] ?? { label: '', qty: '', unit: '' };
  const setLine = (id: number, key: keyof LineFields) => (e: React.ChangeEvent<HTMLInputElement>) => {
    const v = e.target.value;
    setLineFor((d) => ({ ...d, [id]: { ...(d[id] ?? { label: '', qty: '', unit: '' }), [key]: v } }));
    if (act.variables?.id === id) act.reset();
    if (editRefused?.id === id) setEditRefused(undefined);
  };
  // A claim's due: fixed when settled; otherwise its amount times its person's grade's rate in
  // force on the claim's date, n/a when no rate of the grade applies on that date.
  const people = usePeople(sheet);
  const rates = useRates(sheet);
  const floor = useFloor(sheet);
  const late = useLate(sheet);
  const grade = gradesOf(people.data?.find((p) => p.id === personId));
  const me = useSession().data?.user;
  const roles = useRoles(sheet);
  const periods = usePeriods(sheet);
  // whether a claim's period caps the person's OPEN or PENDING claims in it, and they already have that many
  const atCap = (c: { personId: number; dueBy: string }): boolean => {
    const p = periodOf(periods.data, c.dueBy);
    if (p?.cap == null) return false;
    const open = (claims.data ?? []).filter((x) => x.personId === c.personId && (x.status === 'OPEN' || x.status === 'PENDING')
      && p.from <= x.dueBy && x.dueBy <= p.to).length;
    return open >= p.cap;
  };
  const delegations = useDelegations(sheet);
  const today = useSheetToday(sheet);
  const reviewSla = useReviewSla(sheet);
  const pendingSla = usePendingSla(sheet);
  const proofKinds = useProofKinds(sheet);
  // a viewer acts as a steward while a delegation to them covers the sheet's today
  const delegated = today !== undefined
    && (delegations.data ?? []).some((d) => d.user === me && d.from <= today && today <= d.to);
  const viewer = !delegated && (roles.data ?? []).some((r) => r.user === me && r.role.toLowerCase() === 'viewer');

  // The editor follows the store's lock: a claim locked by this user (say, after the sheet is
  // re-loaded) has its editor open; once the lock is gone (saved, cancelled, or the sheet's today
  // changed) the editor is closed.
  const fill = (c: Claim) =>
    setFields({ amount: c.amount, date: c.date, note: c.note, corrects: c.corrects === null ? '' : String(c.corrects), ref: c.ref ?? '',
      tags: (c.tags ?? []).join(', ') });
  useEffect(() => {
    if (!claims.data || !me) return;
    const held = mine.find((c) => c.lockedBy === me);
    if (editingId === undefined) {
      if (held) {
        setEditingId(held.id);
        fill(held);
      }
    } else {
      const cur = mine.find((c) => c.id === editingId);
      const taking = lock.isPending && lock.variables === editingId;
      if (!cur || (cur.lockedBy !== me && !taking)) {
        setEditingId(undefined);
        setFields(EMPTY);
      }
    }
    // only when the store's claims change
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [claims.data, me]);
  const putClaim = (c: Claim) => {
    qc.setQueryData<Claim[]>(claimsKey(sheet), (all) => all?.map((x) => (x.id === c.id ? c : x)));
    // a change answers with the claim as of the sheet's real today: a screen set to a preview date re-reads it
    if (getPreview() !== '') void qc.invalidateQueries({ queryKey: claimsKey(sheet) });
  };

  const submitOnce = useSubmitOnce();
  const actOnce = useSubmitOnce();
  const base = `/api/sheets/${encodeURIComponent(sheet)}`;
  const save = useMutation({
    mutationFn: async (body: Fields) => {
      if (!CLAIM_AMOUNT.test(body.amount.trim())) throw new Error('amount');
      if (editing) await locking.current;
      return editing
        ? putJson<Claim>(`${base}/claims/${editing.id}`, body)
        : postJson<Claim>(`${base}/people/${personId}/claims`, body);
    },
    onSuccess: async () => {
      setFields(EMPTY);
      setEditingId(undefined);
      await Promise.all([
        qc.invalidateQueries({ queryKey: claimsKey(sheet) }),
        qc.invalidateQueries({ queryKey: tagsKey(sheet) }),
      ]);
    },
    // the store refused the editor's save: the claim is left as it was, the error stays shown, and the editor is
    // closed (its lock released), so the form is back to adding
    onError: (e) => {
      if (!(e instanceof HttpError) || editingId === undefined) return;
      unlock.mutate(editingId);
      setEditingId(undefined);
      setFields(EMPTY);
    },
  });

  // A status change on one of the claims: refused by the store when the claim's status does not
  // allow it, shown as that claim's error until the next action on it.
  const act = useMutation({
    mutationFn: async ({ id, action, reason, personId, until, amount, date, text, line, kind, share, user }: { id: number; action: StatusAction; reason?: string; personId?: string; until?: string; amount?: string; date?: string; text?: string; line?: LineFields; kind?: string; share?: string; user?: string }) => {
      if (action === 'assign-review' && !(user ?? '').trim()) throw new HttpError('user', 400);
      if (action === 'share' && (!personId || !/^\s*\d{1,3}(\.\d{1,2})?\s*$/.test(share ?? ''))) throw new HttpError('share', 400);
      if (action === 'comment' && !(text ?? '').trim()) throw new HttpError('empty comment', 400);
      if (action === 'line' && (!(line?.label ?? '').trim() || !/^\s*\d{1,6}\s*$/.test(line?.qty ?? '') || Number(line?.qty) < 1
        || !/^\s*\d{1,10}(\.\d{1,2})?\s*$/.test(line?.unit ?? ''))) throw new HttpError('line', 400);
      return postJson<Claim>(`${base}/claims/${id}/${action}`,
        action === 'reject' || action === 'void' ? { reason: reason ?? '' }
          : action === 'reassign' ? { personId: personId ? Number(personId) : null }
          : action === 'share' ? { personId: Number(personId), share: (share ?? '').trim() }
            : action === 'defer' ? { until: until ?? '' }
              : action === 'split' || action === 'settle-part' ? { amount: amount ?? '' }
                : action === 'redate' || action === 'due-by' ? { date: date ?? '' }
                  : action === 'comment' ? { text: text ?? '' }
                  : action === 'assign-review' ? { user: (user ?? '').trim() }
                  : action === 'line' ? { label: line?.label ?? '', qty: line?.qty ?? '', unit: line?.unit ?? '' }
                  : action === 'proof' ? { kind: kind ? kind : null }
                  : action === 'settle' ? { on: (date ?? '').trim() }
                  : {});
    },
    onSuccess: async (_c, { id, action }) => {
      if (action === 'reject') setReasons((r) => ({ ...r, [id]: '' }));
      if (action === 'void') setVoidWhy((r) => ({ ...r, [id]: '' }));
      if (action === 'reassign') setMoveTo((m) => ({ ...m, [id]: '' }));
      if (action === 'share') {
        setShareWith((m) => ({ ...m, [id]: '' }));
        setSharePct((m) => ({ ...m, [id]: '' }));
      }
      if (action === 'defer') setDeferTo((d) => ({ ...d, [id]: '' }));
      if (action === 'split') setSplitOff((d) => ({ ...d, [id]: '' }));
      if (action === 'settle-part') setSettlePartOf((d) => ({ ...d, [id]: '' }));
      if (action === 'redate') setRedateTo((d) => ({ ...d, [id]: '' }));
      if (action === 'due-by') setDueByTo((d) => ({ ...d, [id]: '' }));
      if (action === 'settle') setSettleOn((d) => ({ ...d, [id]: '' }));
      if (action === 'comment') setCommentText((d) => ({ ...d, [id]: '' }));
      if (action === 'assign-review') setReviewUser((d) => ({ ...d, [id]: '' }));
      if (action === 'proof') setProofKind((d) => ({ ...d, [id]: '' }));
      if (action === 'line') setLineFor((d) => ({ ...d, [id]: { label: '', qty: '', unit: '' } }));
      await qc.invalidateQueries({ queryKey: claimsKey(sheet) });
    },
  });
  const changeStatus = (id: number, action: StatusAction) => {
    actOnce(() => {
      act.reset();
      if (editRefused?.id === id) setEditRefused(undefined);
      return act.mutateAsync({
        id,
        action,
        reason: action === 'reject' ? reasons[id] ?? '' : action === 'void' ? voidWhy[id] ?? '' : undefined,
        personId: action === 'reassign' ? moveTo[id] ?? '' : action === 'share' ? shareWith[id] ?? '' : undefined,
        share: action === 'share' ? sharePct[id] ?? '' : undefined,
        until: action === 'defer' ? deferTo[id] ?? '' : undefined,
        amount: action === 'split' ? splitOff[id] ?? '' : action === 'settle-part' ? settlePartOf[id] ?? '' : undefined,
        date: action === 'redate' ? redateTo[id] ?? '' : action === 'due-by' ? dueByTo[id] ?? '' : action === 'settle' ? settleOn[id] ?? '' : undefined,
        text: action === 'comment' ? commentText[id] ?? '' : undefined,
        line: action === 'line' ? lineOf(id) : undefined,
        kind: action === 'proof' ? proofKind[id] ?? '' : undefined,
        user: action === 'assign-review' ? reviewUser[id] ?? '' : undefined,
      });
    });
  };

  // Taking a claim's lock — the editor opens at once, and closes again with the claim's error when
  // the store refuses the lock — and giving it up (cancel). A save waits for the lock first.
  const locking = useRef<Promise<unknown>>(Promise.resolve());
  const lock = useMutation({
    mutationFn: (id: number) => postJson<Claim>(`${base}/claims/${id}/lock`, {}),
    onSuccess: (c) => putClaim(c),
    onError: (e, id) => {
      setEditingId((cur) => (cur === id ? undefined : cur));
      setFields(EMPTY);
      setEditRefused({
        id,
        message: e instanceof HttpError && e.status === 403
          ? 'Your role is not allowed to change anything on this sheet, so it cannot edit a claim.'
          : e instanceof HttpError && e.status === 423
            ? 'Someone else has this claim open for editing; try again once they save or cancel.'
            : 'Only a DRAFT claim, not due inside a closed period, can be edited.',
      });
    },
  });
  // A DRAFT's amount changed in its row: the claim form's rules, its other fields kept as they are.
  const [inlineAmount, setInlineAmount] = useState<Record<number, string>>({});
  const inlineOnce = useSubmitOnce();
  const inline = useMutation({
    mutationFn: async ({ c, amount }: { c: Claim; amount: string }) => {
      if (!CLAIM_AMOUNT.test(amount.trim())) throw new HttpError('amount', 400);
      return putJson<Claim>(`${base}/claims/${c.id}`, {
        amount: amount.trim(), date: c.date, note: c.note, corrects: c.corrects === null ? '' : String(c.corrects),
        ref: c.ref ?? '', tags: (c.tags ?? []).join(','),
      });
    },
    onSuccess: async (_c, { c }) => {
      setInlineAmount((a) => ({ ...a, [c.id]: '' }));
      await qc.invalidateQueries({ queryKey: claimsKey(sheet) });
    },
    onError: (e, { c }) => {
      setEditRefused({
        id: c.id,
        message: e instanceof HttpError && e.status === 403
          ? 'Your role is not allowed to change anything on this sheet, so it cannot edit a claim.'
          : e instanceof HttpError && e.status === 423
            ? 'Someone else has this claim open for editing; try again once they save or cancel.'
            : e instanceof HttpError && e.status === 400
              ? 'Enter an amount with up to two decimals (negative only for a correction).'
              : 'Only a DRAFT claim, not due inside a closed period, can be edited; a negative amount must correct a SETTLED claim; a claim with lines keeps their total as its amount.',
      });
    },
  });
  const saveInline = (c: Claim) => {
    inlineOnce(async () => {
      if (act.variables?.id === c.id) act.reset();
      const refuse = (message: string) => setEditRefused({ id: c.id, message });
      if (c.status === 'DELETED') {
        refuse('A deleted claim cannot be edited; restore it first (only on the day it was deleted).');
        return;
      }
      if (c.status !== 'DRAFT') {
        refuse(`Only a DRAFT claim can be edited; void this ${c.status} claim and add a new one instead.`);
        return;
      }
      if (viewer) {
        refuse('Your role is not allowed to change anything on this sheet, so it cannot edit a claim.');
        return;
      }
      if (periodOf(periods.data, c.dueBy)?.closed) {
        refuse('This claim is due inside a closed period, so it cannot be edited.');
        return;
      }
      if (c.lockedBy && c.lockedBy !== me) {
        refuse(`${c.lockedBy} has this claim open for editing; try again once they save or cancel.`);
        return;
      }
      setEditRefused(undefined);
      await inline.mutateAsync({ c, amount: inlineAmount[c.id] ?? '' }).catch(() => undefined);
    });
  };
  const unlock = useMutation({
    mutationFn: (id: number) => postJson<Claim>(`${base}/claims/${id}/unlock`, {}),
    onSuccess: (c) => putClaim(c),
  });

  // A DRAFT claim made from one of the sheet's templates: its amount and note as they are now, dated like a claim
  // with no date, by every rule of the claim form — a refusal shows as the claim form's error.
  const templates = useTemplates(sheet);
  const [template, setTemplate] = useState('');
  const templateOnce = useSubmitOnce();
  const fromTemplate = useMutation({
    mutationFn: (name: string) => {
      if (name === '') return Promise.reject(new Error('template'));
      return postJson<Claim>(`${base}/people/${personId}/claims/from-template`, { name });
    },
    onSuccess: () => qc.invalidateQueries({ queryKey: claimsKey(sheet) }),
  });

  const set = (key: keyof Fields) => (e: React.ChangeEvent<HTMLInputElement>) => {
    setFields((f) => ({ ...f, [key]: e.target.value }));
    save.reset();
    fromTemplate.reset();
  };
  const open = (c: Claim) => {
    save.reset();
    fromTemplate.reset();
    if (act.variables?.id === c.id) act.reset();
    const refuse = (message: string) => setEditRefused({ id: c.id, message });
    if (c.status === 'DELETED') {
      refuse('A deleted claim cannot be edited; restore it first (only on the day it was deleted).');
      return;
    }
    if (c.status !== 'DRAFT') {
      refuse(`Only a DRAFT claim can be edited; void this ${c.status} claim and add a new one instead.`);
      return;
    }
    if (viewer) {
      refuse('Your role is not allowed to change anything on this sheet, so it cannot edit a claim.');
      return;
    }
    if (periodOf(periods.data, c.dueBy)?.closed) {
      refuse('This claim is due inside a closed period, so it cannot be edited.');
      return;
    }
    if (c.lockedBy && c.lockedBy !== me) {
      refuse(`${c.lockedBy} has this claim open for editing; try again once they save or cancel.`);
      return;
    }
    setEditRefused(undefined);
    const was = editingId;
    setEditingId(c.id);
    fill(c);
    if (was === c.id) return;
    if (was !== undefined) unlock.mutate(was);
    const taken = lock.mutateAsync(c.id);
    taken.catch(() => undefined);
    locking.current = taken;
  };
  const close = () => {
    save.reset();
    fromTemplate.reset();
    if (editingId !== undefined) unlock.mutate(editingId);
    setEditingId(undefined);
    setFields(EMPTY);
  };

  return (
    <td>
      <ul data-testid="claims">
        {mine.map((c) => {
          const due = claimDue(c, grade, rates.data, floor, late);
          return (
          <li key={c.id} data-testid={`claim-row-${c.id}`}>
            <span data-testid="claim-number">{c.number ?? ''}</span>{' '}
            <span data-testid="claim-amount">{fig(c.amount)}</span>{' '}
            <span data-testid="claim-date">{c.date}</span>{' '}
            <ClaimCells.Slot sheet={sheet} claimId={c.id} date={c.date} dueBy={c.dueBy} />{' '}
            <span data-testid="claim-note">{c.note}</span>{' '}
            ref <span data-testid="claim-ref">{c.ref ?? ''}</span>{' '}
            tags <span data-testid="claim-tags">{(c.tags ?? []).join(', ')}</span>{' '}
            <span data-testid="claim-due">{due === undefined ? NA : fig(format(due))}</span>{' '}
            <span data-testid="claim-status">{c.status}</span>{' '}
            <span data-testid="claim-batch">{c.settleBatch ?? ''}</span>{' '}
            <span data-testid="claim-opened-by">{c.openedBy ?? ''}</span>{' '}
            <span data-testid="claim-corrects">{c.corrects ?? ''}</span>{' '}
            <span data-testid="claim-stated">{c.stated ? 'yes' : 'no'}</span>{' '}
            deferred <span data-testid="claim-deferred">
              {c.deferred
                // a voided claim still shows the deferral it was voided under, until its date is reached
                || (c.status === 'VOID' && today !== undefined && c.deferredUntil != null && c.deferredUntil > today)
                ? 'yes' : 'no'}
            </span>{' '}
            until <span data-testid="claim-deferred-until">{c.deferredUntil ?? ''}</span>{' '}
            split from <span data-testid="claim-split-from">{c.splitFrom ?? ''}</span>{' '}
            proofs <span data-testid="claim-proofs">{c.proofs ?? 0}</span>{' '}
            (receipts <span data-testid="claim-proofs-receipt">{c.proofsReceipt ?? 0}</span>,{' '}
            photos <span data-testid="claim-proofs-photo">{c.proofsPhoto ?? 0}</span>){' '}
            late entry <span data-testid="claim-late-entry">{c.lateEntry ? 'yes' : 'no'}</span>{' '}
            review late <span data-testid="claim-review-late">{isReviewLate(c, reviewSla, today) ? 'yes' : 'no'}</span>{' '}
            pending late <span data-testid="claim-pending-late">{isPendingLate(c, pendingSla, today) ? 'yes' : 'no'}</span>{' '}
            review assigned to <span data-testid="claim-review-assigned">{c.reviewAssigned ?? ''}</span>{' '}
            <input
              data-testid="claim-review-user"
              placeholder="Assign review to"
              value={reviewUser[c.id] ?? ''}
              onChange={(e) => {
                const v = e.target.value;
                setReviewUser((d) => ({ ...d, [c.id]: v }));
                if (act.variables?.id === c.id) act.reset();
              }}
            />{' '}
            <button
              type="button"
              data-testid="claim-review-assign"
              disabled={act.isPending && act.variables?.id === c.id}
              onClick={() => changeStatus(c.id, 'assign-review')}
            >
              Assign review
            </button>{' '}
            shared with <span data-testid="claim-shares">
              {(c.shares ?? []).map((s) => `${people.data?.find((p) => p.id === s.personId)?.name ?? ''} ${s.share}`).join(', ')}
            </span>{' '}
            <select
              data-testid="claim-share-select"
              value={shareWith[c.id] ?? ''}
              onChange={(e) => {
                const v = e.target.value;
                setShareWith((m) => ({ ...m, [c.id]: v }));
                if (act.variables?.id === c.id) act.reset();
              }}
            >
              <option value="">Share with…</option>
              {(people.data ?? []).map((p) => (
                <option key={p.id} value={String(p.id)}>{p.name}</option>
              ))}
            </select>{' '}
            <input
              data-testid="claim-share-pct"
              placeholder="Share %"
              value={sharePct[c.id] ?? ''}
              onChange={(e) => {
                const v = e.target.value;
                setSharePct((d) => ({ ...d, [c.id]: v }));
                if (act.variables?.id === c.id) act.reset();
              }}
            />{' '}
            <button
              type="button"
              data-testid="claim-share-add"
              disabled={act.isPending && act.variables?.id === c.id}
              onClick={() => changeStatus(c.id, 'share')}
            >
              Share
            </button>{' '}
            waived <span data-testid="claim-waived">{c.waived ? 'yes' : 'no'}</span>{' '}
            <button
              type="button"
              data-testid="claim-waive"
              disabled={act.isPending && act.variables?.id === c.id}
              onClick={() => changeStatus(c.id, 'waive')}
            >
              Waive late charge
            </button>{' '}
            held <span data-testid="claim-held">{c.held ? 'yes' : 'no'}</span>{' '}
            <button
              type="button"
              data-testid="claim-hold"
              disabled={act.isPending && act.variables?.id === c.id}
              onClick={() => changeStatus(c.id, 'hold')}
            >
              {c.held ? 'Release' : 'Hold'}
            </button>{' '}
            reminded <span data-testid="claim-reminded">{c.remindedOn ?? ''}</span>{' '}
            <button
              type="button"
              data-testid="claim-remind"
              disabled={act.isPending && act.variables?.id === c.id}
              onClick={() => changeStatus(c.id, 'remind')}
            >
              Remind
            </button>{' '}
            <select
              data-testid="claim-proof-kind"
              value={proofKind[c.id] ?? ''}
              onChange={(e) => {
                const v = e.target.value;
                setProofKind((d) => ({ ...d, [c.id]: v }));
                if (act.variables?.id === c.id) act.reset();
              }}
            >
              <option value="">Proof kind… (receipt)</option>
              <option value="receipt">receipt</option>
              <option value="photo">photo</option>
            </select>{' '}
            <button
              type="button"
              data-testid="claim-proof"
              disabled={act.isPending && act.variables?.id === c.id}
              onClick={() => changeStatus(c.id, 'proof')}
            >
              Add proof
            </button>{' '}
            <input
              data-testid="claim-settle-date"
              type="date"
              aria-label="Settle as of"
              title="Settle as of (blank: now)"
              value={settleOn[c.id] ?? ''}
              onChange={(e) => {
                const v = e.target.value;
                setSettleOn((d) => ({ ...d, [c.id]: v }));
                if (act.variables?.id === c.id) act.reset();
              }}
            />{' '}
            {STATUS_ACTIONS.map(({ action, label }) => (
              <button
                key={action}
                type="button"
                data-testid={`claim-${action}`}
                disabled={act.isPending && act.variables?.id === c.id}
                onClick={() => changeStatus(c.id, action)}
              >
                {label}
              </button>
            ))}{' '}
            <select
              data-testid="claim-void-reason"
              value={voidWhy[c.id] ?? ''}
              onChange={(e) => {
                const v = e.target.value;
                setVoidWhy((r) => ({ ...r, [c.id]: v }));
                if (act.variables?.id === c.id) act.reset();
              }}
            >
              <option value="">Void reason…</option>
              {(voidReasons.data ?? []).map((r) => (
                <option key={r} value={r}>{r}</option>
              ))}
            </select>{' '}
            <input
              data-testid="claim-reject-reason"
              placeholder="Reason"
              value={reasons[c.id] ?? ''}
              onChange={(e) => {
                const v = e.target.value;
                setReasons((r) => ({ ...r, [c.id]: v }));
                if (act.variables?.id === c.id) act.reset();
              }}
            />{' '}
            <button
              type="button"
              data-testid="claim-reject"
              disabled={act.isPending && act.variables?.id === c.id}
              onClick={() => changeStatus(c.id, 'reject')}
            >
              Reject
            </button>{' '}
            <select
              data-testid="claim-reassign-to"
              value={moveTo[c.id] ?? ''}
              onChange={(e) => {
                const v = e.target.value;
                setMoveTo((m) => ({ ...m, [c.id]: v }));
                if (act.variables?.id === c.id) act.reset();
              }}
            >
              <option value="">Move to…</option>
              {(people.data ?? []).filter((p) => p.id !== personId).map((p) => (
                <option key={p.id} value={String(p.id)}>{p.name}</option>
              ))}
            </select>{' '}
            <button
              type="button"
              data-testid="claim-reassign"
              disabled={act.isPending && act.variables?.id === c.id}
              onClick={() => changeStatus(c.id, 'reassign')}
            >
              Move
            </button>{' '}
            <input
              data-testid="claim-defer-date"
              placeholder="Defer until YYYY-MM-DD"
              value={deferTo[c.id] ?? ''}
              onChange={(e) => {
                const v = e.target.value;
                setDeferTo((d) => ({ ...d, [c.id]: v }));
                if (act.variables?.id === c.id) act.reset();
              }}
            />{' '}
            <button
              type="button"
              data-testid="claim-defer"
              disabled={act.isPending && act.variables?.id === c.id}
              onClick={() => changeStatus(c.id, 'defer')}
            >
              Defer
            </button>{' '}
            <input
              data-testid="claim-date-new"
              placeholder="Re-date to YYYY-MM-DD"
              value={redateTo[c.id] ?? ''}
              onChange={(e) => {
                const v = e.target.value;
                setRedateTo((d) => ({ ...d, [c.id]: v }));
                if (act.variables?.id === c.id) act.reset();
              }}
            />{' '}
            <button
              type="button"
              data-testid="claim-redate"
              disabled={act.isPending && act.variables?.id === c.id}
              onClick={() => changeStatus(c.id, 'redate')}
            >
              Re-date
            </button>{' '}
            <input
              data-testid="claim-due-by-new"
              placeholder="Due by YYYY-MM-DD"
              value={dueByTo[c.id] ?? ''}
              onChange={(e) => {
                const v = e.target.value;
                setDueByTo((d) => ({ ...d, [c.id]: v }));
                if (act.variables?.id === c.id) act.reset();
              }}
            />{' '}
            <button
              type="button"
              data-testid="claim-set-due-by"
              disabled={act.isPending && act.variables?.id === c.id}
              onClick={() => changeStatus(c.id, 'due-by')}
            >
              Set due-by
            </button>{' '}
            <input
              data-testid="claim-split-amount"
              placeholder="Split off amount"
              value={splitOff[c.id] ?? ''}
              onChange={(e) => {
                const v = e.target.value;
                setSplitOff((d) => ({ ...d, [c.id]: v }));
                if (act.variables?.id === c.id) act.reset();
              }}
            />{' '}
            <button
              type="button"
              data-testid="claim-split"
              disabled={act.isPending && act.variables?.id === c.id}
              onClick={() => changeStatus(c.id, 'split')}
            >
              Split
            </button>{' '}
            <input
              data-testid="claim-settle-part-amount"
              placeholder="Settle part amount"
              value={settlePartOf[c.id] ?? ''}
              onChange={(e) => {
                const v = e.target.value;
                setSettlePartOf((d) => ({ ...d, [c.id]: v }));
                if (act.variables?.id === c.id) act.reset();
              }}
            />{' '}
            <button
              type="button"
              data-testid="claim-settle-part"
              disabled={act.isPending && act.variables?.id === c.id}
              onClick={() => changeStatus(c.id, 'settle-part')}
            >
              Settle part
            </button>{' '}
            <input
              data-testid="claim-inline-amount"
              placeholder="Amount"
              value={inlineAmount[c.id] ?? ''}
              onChange={(e) => {
                const v = e.target.value;
                setInlineAmount((a) => ({ ...a, [c.id]: v }));
                if (editRefused?.id === c.id) setEditRefused(undefined);
              }}
            />{' '}
            <button
              type="button"
              data-testid="claim-inline-save"
              disabled={inline.isPending && inline.variables?.c.id === c.id}
              onClick={() => saveInline(c)}
            >
              Save amount
            </button>{' '}
            <button type="button" data-testid="claim-edit" onClick={() => open(c)}>
              Edit
            </button>
            {editing?.id === c.id && (
              <button type="button" data-testid="claim-cancel" onClick={close}>
                Cancel
              </button>
            )}
            <input
              data-testid="claim-comment-text"
              placeholder="Comment"
              value={commentText[c.id] ?? ''}
              onChange={(e) => {
                const v = e.target.value;
                setCommentText((d) => ({ ...d, [c.id]: v }));
                if (act.variables?.id === c.id) act.reset();
              }}
            />{' '}
            <button
              type="button"
              data-testid="claim-comment-add"
              disabled={act.isPending && act.variables?.id === c.id}
              onClick={() => changeStatus(c.id, 'comment')}
            >
              Comment
            </button>
            <input data-testid="claim-line-label" placeholder="Line label" value={lineOf(c.id).label} onChange={setLine(c.id, 'label')} />{' '}
            <input data-testid="claim-line-qty" placeholder="Qty" value={lineOf(c.id).qty} onChange={setLine(c.id, 'qty')} />{' '}
            <input data-testid="claim-line-unit" placeholder="Unit amount" value={lineOf(c.id).unit} onChange={setLine(c.id, 'unit')} />{' '}
            <button
              type="button"
              data-testid="claim-line-add"
              disabled={act.isPending && act.variables?.id === c.id}
              onClick={() => changeStatus(c.id, 'line')}
            >
              Add line
            </button>
            <ol data-testid="claim-lines">
              {(c.lines ?? []).map((line, i) => (
                <li key={i} data-testid="claim-lines-line">{line}</li>
              ))}
            </ol>
            <ol data-testid="claim-comments">
              {(c.comments ?? []).map((line, i) => (
                <li key={i} data-testid="claim-comments-line">{line}</li>
              ))}
            </ol>
            <ol data-testid="claim-log">
              {(c.log ?? []).map((line, i) => (
                <li key={i} data-testid="claim-log-line">{line}</li>
              ))}
            </ol>
            {editRefused?.id === c.id ? (
              <span data-testid="claim-error" role="alert">
                {' '}{editRefused.message}
              </span>
            ) : act.isError && act.variables?.id === c.id && (
              <span data-testid="claim-error" role="alert">
                {' '}{act.variables.action === 'assign-review'
                  ? act.error instanceof HttpError && act.error.status === 403
                    ? 'Only a steward can assign a review.'
                    : act.error instanceof HttpError && act.error.status === 400
                      ? 'Enter the user to assign the review to.'
                      : <>Only a REVIEW claim can be assigned for review; this one is {c.status}.</>
                  : act.variables.action === 'comment'
                  ? act.error instanceof HttpError && act.error.status === 403
                    ? 'Your role is not allowed to change anything on this sheet, so it cannot comment on a claim.'
                    : act.error instanceof HttpError && act.error.status === 400
                      ? 'Enter the text of the comment.'
                      : 'This sheet cannot be changed now (it is archived, or shown as of a past date), so the claim cannot be commented.'
                  : act.variables.action === 'line'
                  ? act.error instanceof HttpError && act.error.status === 403
                    ? 'Your role is not allowed to change anything on this sheet, so it cannot add a line to a claim.'
                    : act.error instanceof HttpError && act.error.status === 400
                      ? 'Enter a label, a whole quantity of at least 1 and a unit amount with up to two decimals.'
                      : act.error instanceof HttpError && act.error.status === 423
                        ? 'Someone else has this claim open for editing; try again once they save or cancel.'
                        : <>Only a DRAFT claim, not due inside a closed period, can be given a line; this one is {c.status}.</>
                  : act.variables.action === 'defer'
                  ? act.error instanceof HttpError && act.error.status === 400
                    ? 'Enter the date to defer this claim until as YYYY-MM-DD.'
                    : <>Only an OPEN claim, not due inside a closed period, can be deferred, and only to a date after the sheet&apos;s today.</>
                  : act.variables.action === 'redate'
                  ? act.error instanceof HttpError && act.error.status === 403
                    ? 'Only a steward can re-date a claim.'
                    : act.error instanceof HttpError && act.error.status === 400
                      ? 'Enter the new date for this claim as YYYY-MM-DD.'
                      : <>Only an OPEN or PENDING claim can be re-dated, not when it or the new date is inside a closed period, nor to a date after its person&apos;s retirement.</>
                  : act.variables.action === 'due-by'
                  ? act.error instanceof HttpError && act.error.status === 403
                    ? 'Only a steward can set a claim\'s due-by.'
                    : act.error instanceof HttpError && act.error.status === 400
                      ? 'Enter the new due-by for this claim as YYYY-MM-DD.'
                      : <>Only a DRAFT, OPEN or PENDING claim can have its due-by set, not when its due-by or the new one is inside a closed period.</>
                  : act.variables.action === 'split'
                  ? act.error instanceof HttpError && act.error.status === 403
                    ? 'Your role is not allowed to open a claim, so it cannot split one.'
                    : act.error instanceof HttpError && act.error.status === 400
                      ? 'Enter the amount to split off with up to two decimals.'
                      : <>Only an OPEN claim, not deferred and not due inside a closed period, can be split, by an amount more than 0.00 and less than its amount.</>
                  : act.variables.action === 'settle-part'
                  ? act.error instanceof HttpError && act.error.status === 403
                    ? 'Your role may not split or settle this claim, or you opened or last edited it, so you cannot settle part of it.'
                    : act.error instanceof HttpError && act.error.status === 400
                      ? 'Enter the amount to settle with up to two decimals.'
                      : <>Only an OPEN claim, not deferred and not due inside a closed period, can be part-settled, by an amount more than 0.00 and less than its amount, with a proof when it is above the proof threshold.</>
                  : act.variables.action === 'share'
                  ? act.error instanceof HttpError && act.error.status === 403
                    ? 'Your role is not allowed to share a claim.'
                    : act.error instanceof HttpError && act.error.status === 400
                      ? 'Choose a person and enter a share more than 0.00 with up to two decimals.'
                      : <>A claim is shared only with another person not already holding a share, with the shares at most 100.00 together, and not once SETTLED, VOID or DELETED; this one is {c.status}.</>
                  : act.variables.action === 'waive'
                  ? act.error instanceof HttpError && act.error.status === 403
                    ? 'Only a steward can waive a claim\'s late charge.'
                    : <>Only an OPEN or PENDING claim whose late charge is not already waived can be waived; this one is {c.status}{c.waived ? ', already waived' : ''}.</>
                  : act.variables.action === 'hold'
                  ? act.error instanceof HttpError && act.error.status === 403
                    ? 'Your role is not allowed to hold or release a claim.'
                    : <>Only an OPEN or PENDING claim can be held or released; this one is {c.status}.</>
                  : act.variables.action === 'remind'
                  ? act.error instanceof HttpError && act.error.status === 403
                    ? 'Your role is not allowed to remind a claim.'
                    : <>Only an OPEN or PENDING claim can be reminded, and only once a day (by the sheet&apos;s today).</>
                  : act.variables.action === 'delete'
                  ? <>Only a DRAFT claim, not due inside a closed period, can be deleted; this one is {c.status}.</>
                  : act.variables.action === 'restore'
                  ? <>Only a DELETED claim can be restored, and only on the sheet&apos;s today it was deleted (not due inside a closed period).</>
                  : act.variables.action === 'proof'
                  ? <>A {c.status} claim, or one due inside a closed period, cannot be given a proof.</>
                  : (act.variables.action === 'settle' || act.variables.action === 'approve') && !c.deferred
                    && (c.proofs ?? 0) === 0 && act.error instanceof HttpError && act.error.status === 409
                    && (c.status === 'OPEN' || c.status === 'PENDING')
                  ? 'This claim needs a proof before it can be settled or approved (its due is above the proof threshold), unless it is due inside a closed period.'
                  : (act.variables.action === 'settle' || act.variables.action === 'approve') && !c.deferred
                    && ((c.proofsReceipt ?? 0) === 0 || (c.proofsPhoto ?? 0) === 0)
                    && act.error instanceof HttpError && act.error.status === 409
                    && (c.status === 'OPEN' || c.status === 'PENDING') && proofKinds.length > 0
                    && proofKinds.some((k) => (k === 'photo' ? c.proofsPhoto ?? 0 : c.proofsReceipt ?? 0) === 0)
                  ? `This claim needs a proof of each listed kind (${proofKinds.join(', ')}) before it can be settled or approved (its due is above the proof threshold), unless it is due inside a closed period.`
                  : act.variables.action === 'open' && c.status === 'DRAFT'
                    && act.error instanceof HttpError && act.error.status === 409 && atCap(c)
                  ? `This person already has ${periodOf(periods.data, c.dueBy)?.cap} OPEN or PENDING claims in period ${periodOf(periods.data, c.dueBy)?.name}, its cap; this one cannot be opened.`
                  : act.variables.action === 'open' && c.status === 'DRAFT' && !(c.note ?? '').trim()
                    && act.error instanceof HttpError && act.error.status === 409
                  ? 'This claim needs a note before it can be opened (its due is above the note threshold), unless it is due inside a closed period.'
                  : act.variables.action === 'settle' && c.deferred
                  ? `This claim is deferred until ${c.deferredUntil}; it cannot be settled before then.`
                  : act.variables.action === 'reassign'
                  ? act.error instanceof HttpError && act.error.status === 403
                    ? 'Your role is not allowed to move a claim to another person.'
                    : act.error instanceof HttpError && act.error.status === 400
                      ? 'Choose the person to move this claim to.'
                      : <>A {c.status} claim, or one due inside a closed period or after the chosen person&apos;s retirement, cannot be moved.</>
                  : act.variables.action === 'resettle' && act.error instanceof HttpError && act.error.status === 403
                  ? 'Only a steward can re-settle a claim.'
                  : act.variables.action === 'void' && act.error instanceof HttpError && act.error.status === 400
                  ? 'Choose a reason from the sheet\'s void reasons to void this claim.'
                  : act.variables.action === 'void' && c.status === 'SETTLED'
                  ? act.error instanceof HttpError && act.error.status === 403
                    ? 'Only a steward can void a settled claim.'
                    : 'A settled claim can be voided only within 7 days of its settlement, and not when due inside a closed period.'
                  : act.variables.action === 'review' && act.error instanceof HttpError && act.error.status === 403
                  ? 'Only a steward can review a claim in review.'
                  : act.error instanceof HttpError && act.error.status === 403
                  ? (act.variables.action === 'open' || act.variables.action === 'void')
                    ? `Your role is not allowed to ${act.variables.action} a claim.`
                    : act.variables.action === 'settle' && c.openedBy !== me && c.editedBy !== me
                    ? 'Your role is not allowed to settle a claim.'
                    : c.openedBy === me || c.editedBy === me
                    ? `You ${c.openedBy === me ? 'opened' : 'last edited'} this claim, so someone else must ${act.variables.action === 'approve' ? 'approve' : 'settle'} it.`
                    : 'Only a steward or the person\'s approver can approve or reject a pending claim.'
                  : act.error instanceof HttpError && act.error.status === 400
                    ? act.variables.action === 'settle' ? 'Give the settle-as-of date as YYYY-MM-DD.' : 'Give a reason for rejecting this claim.'
                    : act.variables.action === 'settle' && (act.variables.date ?? '').trim()
                    ? <>A claim is settled as of a date only on or before the sheet&apos;s today, when it was on the sheet then, and only while it may be settled now (a {c.status} claim, or one due inside a closed period, cannot be).</>
                    : <>A {c.status} claim, or one due inside a closed period, cannot be {DONE[act.variables.action]}.</>}
              </span>
            )}
          </li>
          );
        })}
      </ul>
      <form
        data-testid="claim-form"
        onSubmit={(e) => {
          e.preventDefault();
          submitOnce(() => {
            save.reset();
            fromTemplate.reset();
            return save.mutateAsync(fields);
          });
        }}
      >
        <input data-testid="claim-form-amount" placeholder="Amount" value={fields.amount} onChange={set('amount')} />{' '}
        <input data-testid="claim-form-date" placeholder="YYYY-MM-DD" value={fields.date} onChange={set('date')} />{' '}
        <input data-testid="claim-form-note" placeholder="Note" value={fields.note} onChange={set('note')} />{' '}
        <input data-testid="claim-form-corrects" placeholder="Corrects no." value={fields.corrects} onChange={set('corrects')} />{' '}
        <input data-testid="claim-form-ref" placeholder="Reference" value={fields.ref} onChange={set('ref')} />{' '}
        <input data-testid="claim-form-tags" placeholder="Tags, comma separated" value={fields.tags} onChange={set('tags')} />{' '}
        <button type="submit" data-testid="claim-form-submit" disabled={save.isPending}>
          {editing ? 'Save claim' : 'Add claim'}
        </button>
        {fromTemplate.isError && !save.isError && (
          <span data-testid="claim-form-error" role="alert">
            {fromTemplate.error instanceof HttpError && fromTemplate.error.status === 409
              ? 'A claim from this template cannot be added: it would be due inside a closed period or after its person\'s retirement.'
              : 'Choose one of the sheet\'s templates.'}
          </span>
        )}
        {save.isError && (
          <span data-testid="claim-form-error" role="alert">
            {save.error instanceof HttpError && save.error.status === 409
              ? 'A claim due inside a closed period or after its person\'s retirement, or one no longer a DRAFT, cannot be added or changed; a negative amount (a correction) must name, by number, a SETTLED claim of this person; and a reference may be used only once on the sheet (whatever its case); a claim with lines keeps their total as its amount.'
              : 'Enter an amount with up to two decimals (negative for a correction), a real date as YYYY-MM-DD, and a claim number to correct.'}
          </span>
        )}
      </form>
      <div data-testid="claim-template">
        <select
          data-testid="claim-template-select"
          value={template}
          onChange={(e) => {
            setTemplate(e.target.value);
            fromTemplate.reset();
          }}
        >
          <option value="">Choose a template</option>
          {(templates.data ?? []).map((t) => (
            <option key={t.name} value={t.name}>
              {t.name}
            </option>
          ))}
        </select>{' '}
        <button
          type="button"
          data-testid="claim-template-add"
          disabled={fromTemplate.isPending}
          onClick={() =>
            templateOnce(() => {
              save.reset();
              fromTemplate.reset();
              return fromTemplate.mutateAsync(template);
            })
          }
        >
          Add from template
        </button>
      </div>
    </td>
  );
}

export const contributions = [
  PeopleHead.fill({ order: 20, Component: ClaimsHead }),
  PersonCells.fill({ order: 20, Component: PersonClaims }),
];
