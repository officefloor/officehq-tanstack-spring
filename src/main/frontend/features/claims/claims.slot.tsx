import { useEffect, useRef, useState } from 'react';
import type { FormEvent } from 'react';
import { useSubmitOnce } from '../../api/submitOnce';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { HttpError, getJson, postJson, putJson } from '../../api/http';
import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import { usePeople } from '../people/people';
import type { Person } from '../people/people';
import { AMOUNT, CLAIM_NUMBER, SIGNED_AMOUNT, claimsKey, claimsRootKey, personClaimsPath, useClaims, useClaimSummary } from './claims';
import type { Claim, ClaimAction } from './claims';
import { dueKey, useDues } from '../due/due';
import { periodOf, usePeriods } from '../periods/periods';
import { setClaimSelected, useSelectedClaims } from './selection';
import { useVoidReasons } from '../voidreasons/voidReasons';
import { useTemplates } from '../templates/templates';
import { useColumnShown } from '../columns/columns';

const ISO_DATE = /^\d{4}-\d{2}-\d{2}$/;

function validDate(s: string): boolean {
  if (!ISO_DATE.test(s)) return false;
  const [y, m, d] = s.split('-').map(Number);
  const dt = new Date(Date.UTC(y, m - 1, d));
  return dt.getUTCFullYear() === y && dt.getUTCMonth() === m - 1 && dt.getUTCDate() === d;
}

/** The status changes offered on each claim; the server refuses one its status does not allow. */
const ACTIONS: [ClaimAction, string][] = [
  ['open', 'Open'],
  ['review', 'Review'],
  ['settle', 'Settle'],
  ['void', 'Void'],
  ['approve', 'Approve'],
  ['resettle', 'Re-settle'],
  ['delete', 'Delete'],
  ['restore', 'Restore'],
];
const PAST: Record<ClaimAction, string> = {
  open: 'opened',
  review: 'reviewed',
  settle: 'settled',
  void: 'voided',
  approve: 'approved',
  reject: 'rejected',
  resettle: 're-settled',
  delete: 'deleted',
  restore: 'restored',
};

/** A person's claimed: their OPEN, PENDING and SETTLED claims added up, corrections left out. */
function ClaimedCell({ user, sheet, person }: { user: string; sheet: string; person: Person }) {
  const summary = useClaimSummary(sheet);
  if (!useColumnShown(user, sheet, 'claimed')) return null;
  return <td data-testid="person-claimed">{summary.data ? (summary.data.claimed[person.id] ?? '0.00') : ''}</td>;
}

/** A person's claims, newest first, and the form that adds (or edits) one. */
function ClaimsCell({ user, sheet, person }: { user: string; sheet: string; person: Person }) {
  const claims = useClaims(sheet);
  const dues = useDues(sheet);
  const periods = usePeriods(sheet);
  const queryClient = useQueryClient();
  const selected = useSelectedClaims();
  const [editing, setEditing] = useState<number | undefined>(undefined);
  const [amount, setAmount] = useState('');
  const [date, setDate] = useState('');
  const [note, setNote] = useState('');
  const [corrects, setCorrects] = useState('');
  const [ref, setRef] = useState('');
  const [tags, setTags] = useState('');
  const [error, setError] = useState('');
  const [rowErrors, setRowErrors] = useState<Record<number, string>>({});
  const [timelines, setTimelines] = useState<Record<number, string[]>>({});
  const [reasons, setReasons] = useState<Record<number, string>>({});
  const [commentText, setCommentText] = useState<Record<number, string>>({});
  const [lineDraft, setLineDraft] = useState<Record<number, { label: string; qty: string; unit: string }>>({});
  const [voidWith, setVoidWith] = useState<Record<number, string>>({});
  const voidReasons = useVoidReasons(sheet);
  const [moveTo, setMoveTo] = useState<Record<number, string>>({});
  const [deferTo, setDeferTo] = useState<Record<number, string>>({});
  // The person each claim is to be shared with (by id), and the share they are to hold.
  const [shareWith, setShareWith] = useState<Record<number, string>>({});
  const [sharePct, setSharePct] = useState<Record<number, string>>({});
  const [splitOff, setSplitOff] = useState<Record<number, string>>({});
  const [settleOff, setSettleOff] = useState<Record<number, string>>({});
  // The date each claim is to be settled as of; blank: the sheet's today, as it stands now.
  const [settleOn, setSettleOn] = useState<Record<number, string>>({});
  const [redateTo, setRedateTo] = useState<Record<number, string>>({});
  const [dueByTo, setDueByTo] = useState<Record<number, string>>({});
  const [inlineAmount, setInlineAmount] = useState<Record<number, string>>({});
  const people = usePeople(sheet);
  const others = (people.data ?? []).filter((p) => p.id !== person.id);

  // The claim's timeline: the audit lines about it, newest first, read afresh on each press.
  const timeline = useMutation({
    mutationFn: (id: number) => getJson<string[]>(`${personClaimsPath(sheet, person.id)}/${id}/timeline`),
    onSuccess: (lines, id) => setTimelines((m) => ({ ...m, [id]: lines })),
  });
  const showTimeline = (id: number) => {
    clearRowError(id);
    setTimelines((m) => ({ ...m, [id]: [] }));
    timeline.mutate(id);
  };

  const clearRowError = (id: number) =>
    setRowErrors((errs) => {
      if (!(id in errs)) return errs;
      const next = { ...errs };
      delete next[id];
      return next;
    });

  const mine = (claims.data ?? []).filter((c) => c.personId === person.id);

  const reset = () => {
    setEditing(undefined);
    setAmount('');
    setDate('');
    setNote('');
    setCorrects('');
    setRef('');
    setTags('');
    setError('');
  };

  const once = useSubmitOnce();
  const save = useMutation({
    onSettled: once.release,
    mutationFn: (body: {
      id?: number;
      amount: string;
      date: string | null;
      note: string;
      corrects: string | null;
      ref: string | null;
      tags: string;
    }) => {
      const payload = {
        user,
        amount: body.amount,
        date: body.date,
        note: body.note,
        corrects: body.corrects,
        ref: body.ref,
        tags: body.tags,
      };
      return body.id === undefined
        ? postJson<Claim>(personClaimsPath(sheet, person.id), payload)
        : putJson<Claim>(`${personClaimsPath(sheet, person.id)}/${body.id}`, payload);
    },
    onSuccess: async () => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: claimsRootKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: dueKey(sheet) }),
      ]);
      reset();
    },
    onError: (e, body) => {
      if (e instanceof HttpError && e.status === 422) {
        // The reference is already used on the sheet: nothing is saved; an editor stays open.
        setError('That reference is already used on this sheet.');
      } else if (body.id !== undefined && e instanceof HttpError && e.status === 423) {
        // Only a DRAFT can be edited: the refusal shows on the claim; the editor stays open.
        const id = body.id;
        setRowErrors((errs) => ({ ...errs, [id]: 'Only a draft claim can be edited; void it and add a new one.' }));
      } else if (body.id !== undefined && e instanceof HttpError && e.status === 409) {
        // Another user is editing the claim, or it is in a closed period: the editor stays open.
        const id = body.id;
        setRowErrors((errs) => ({ ...errs, [id]: 'That claim cannot be saved now: another user is editing it, or it is in a closed period.' }));
      } else if (
        body.id !== undefined &&
        e instanceof HttpError &&
        e.status === 400 &&
        (claims.data ?? []).some((c) => c.id === body.id && c.lines.length > 0)
      ) {
        // A claim with lines takes its amount from them: no typed amount can ever be saved, so the
        // editor is closed (and the claim released) while the refusal shows on the form.
        const id = body.id;
        reset();
        unlock.mutate(id);
        setError('A claim with lines takes its amount from them; add a line instead.');
      } else {
        setError('That claim could not be saved.');
      }
    },
  });

  const changeStatus = useMutation({
    mutationFn: (body: { id: number; action: ClaimAction; reason?: string; on?: string }) =>
      postJson<Claim>(
        `${personClaimsPath(sheet, person.id)}/${body.id}/${body.action}`,
        body.on !== undefined ? { user, on: body.on } : body.reason === undefined ? { user } : { user, reason: body.reason },
      ),
    onSuccess: async (_c, body) => {
      if (body.action === 'settle') setSettleOn((r) => ({ ...r, [body.id]: '' }));
      if (body.action === 'reject') setReasons((r) => ({ ...r, [body.id]: '' }));
      if (body.action === 'void') setVoidWith((r) => ({ ...r, [body.id]: '' }));
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: claimsRootKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: dueKey(sheet) }),
      ]);
    },
    onError: (_e, body) =>
      setRowErrors((errs) => ({ ...errs, [body.id]: `That claim cannot be ${PAST[body.action]} now.` })),
  });

  // The kind chosen for each claim's next proof; blank: none chosen (a receipt).
  const [proofKinds, setProofKinds] = useState<Record<number, string>>({});
  const proof = useMutation({
    mutationFn: (id: number) =>
      postJson<Claim>(`${personClaimsPath(sheet, person.id)}/${id}/proof`, { user, kind: proofKinds[id] ?? '' }),
    onSuccess: async (_c, id) => {
      setProofKinds((was) => ({ ...was, [id]: '' }));
      await queryClient.invalidateQueries({ queryKey: claimsRootKey(sheet) });
    },
    onError: (_e, id) =>
      setRowErrors((errs) => ({
        ...errs,
        [id]: 'A proof cannot be added to that claim: not to a settled or void claim, nor one in a closed period.',
      })),
  });

  const addProof = (id: number) => {
    clearRowError(id);
    proof.mutate(id);
  };

  const commenter = useMutation({
    mutationFn: (body: { id: number; text: string }) =>
      postJson<Claim>(`${personClaimsPath(sheet, person.id)}/${body.id}/comments`, { user, text: body.text }),
    onSuccess: async (_c, body) => {
      setCommentText((m) => ({ ...m, [body.id]: '' }));
      await queryClient.invalidateQueries({ queryKey: claimsRootKey(sheet) });
    },
    onError: (_e, body) =>
      setRowErrors((errs) => ({
        ...errs,
        [body.id]: 'That comment cannot be added: it must not be empty, and the sheet must be open to change.',
      })),
  });

  const addComment = (id: number) => {
    clearRowError(id);
    commenter.mutate({ id, text: commentText[id] ?? '' });
  };

  const liner = useMutation({
    mutationFn: (body: { id: number; label: string; qty: number; unit: string }) =>
      postJson<Claim>(`${personClaimsPath(sheet, person.id)}/${body.id}/lines`, {
        user,
        label: body.label,
        qty: body.qty,
        unit: body.unit,
      }),
    onSuccess: async (_c, body) => {
      setLineDraft((m) => ({ ...m, [body.id]: { label: '', qty: '', unit: '' } }));
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: claimsRootKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: dueKey(sheet) }),
      ]);
    },
    onError: (e, body) => {
      const why =
        e instanceof HttpError && e.status === 423
          ? 'Only a draft claim takes lines.'
          : e instanceof HttpError && e.status === 403
            ? 'You may not edit claims on this sheet.'
            : e instanceof HttpError && e.status === 409
              ? 'That line cannot be added now: another user is editing the claim, or it is in a closed period.'
              : 'That line cannot be added: it needs a label, a whole quantity of at least 1 and a unit amount with up to two decimals.';
      setRowErrors((errs) => ({ ...errs, [body.id]: why }));
    },
  });

  const addLine = (id: number) => {
    clearRowError(id);
    const d = lineDraft[id] ?? { label: '', qty: '', unit: '' };
    const label = d.label.trim();
    const qty = d.qty.trim();
    const unit = d.unit.trim();
    if (label === '' || !/^\d+$/.test(qty) || Number(qty) < 1 || !AMOUNT.test(unit)) {
      setRowErrors((errs) => ({
        ...errs,
        [id]: 'A line needs a label, a whole quantity of at least 1 and a unit amount with up to two decimals.',
      }));
      return;
    }
    liner.mutate({ id, label, qty: Number(qty), unit });
  };

  const setLineField = (id: number, field: 'label' | 'qty' | 'unit', v: string) => {
    setLineDraft((m) => ({ ...m, [id]: { ...(m[id] ?? { label: '', qty: '', unit: '' }), [field]: v } }));
    clearRowError(id);
  };

  const reminder = useMutation({
    mutationFn: (id: number) => postJson<Claim>(`${personClaimsPath(sheet, person.id)}/${id}/remind`, { user }),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: claimsRootKey(sheet) });
    },
    onError: (_e, id) =>
      setRowErrors((errs) => ({
        ...errs,
        [id]: 'That claim cannot be reminded: only an open or pending claim, once a day.',
      })),
  });

  const remind = (id: number) => {
    clearRowError(id);
    reminder.mutate(id);
  };

  const reassign = useMutation({
    mutationFn: (body: { id: number; toPersonId: number }) =>
      postJson<Claim>(`${personClaimsPath(sheet, person.id)}/${body.id}/reassign`, {
        user,
        toPersonId: body.toPersonId,
      }),
    onSuccess: async (_c, body) => {
      setMoveTo((m) => ({ ...m, [body.id]: '' }));
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: claimsRootKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: dueKey(sheet) }),
      ]);
    },
    onError: (_e, body) =>
      setRowErrors((errs) => ({ ...errs, [body.id]: 'That claim cannot be moved to that person now.' })),
  });

  const shareClaim = useMutation({
    mutationFn: (body: { id: number; personId: number; share: string }) =>
      postJson<Claim>(`${personClaimsPath(sheet, person.id)}/${body.id}/share`, {
        user,
        personId: body.personId,
        share: body.share,
      }),
    onSuccess: async (_c, body) => {
      setShareWith((m) => ({ ...m, [body.id]: '' }));
      setSharePct((m) => ({ ...m, [body.id]: '' }));
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: claimsRootKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: dueKey(sheet) }),
      ]);
    },
    onError: (_e, body) =>
      setRowErrors((errs) => ({
        ...errs,
        [body.id]:
          'That claim cannot be shared: not with its own person or a holder already, not above 100.00 in all, and not once settled, void or deleted.',
      })),
  });

  const deferClaim = useMutation({
    mutationFn: (body: { id: number; until: string }) =>
      postJson<Claim>(`${personClaimsPath(sheet, person.id)}/${body.id}/defer`, { user, until: body.until }),
    onSuccess: async (_c, body) => {
      setDeferTo((m) => ({ ...m, [body.id]: '' }));
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: claimsRootKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: dueKey(sheet) }),
      ]);
    },
    onError: (_e, body) =>
      setRowErrors((errs) => ({
        ...errs,
        [body.id]: 'That claim cannot be deferred: only an open claim, outside a closed period, to a date after today.',
      })),
  });

  const splitClaim = useMutation({
    mutationFn: (body: { id: number; amount: string }) =>
      postJson<Claim>(`${personClaimsPath(sheet, person.id)}/${body.id}/split`, { user, amount: body.amount }),
    onSuccess: async (_c, body) => {
      setSplitOff((m) => ({ ...m, [body.id]: '' }));
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: claimsRootKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: dueKey(sheet) }),
      ]);
    },
    onError: (_e, body) =>
      setRowErrors((errs) => ({
        ...errs,
        [body.id]:
          'That claim cannot be split: only an open claim, outside a closed period, by an amount above 0.00 and below its own.',
      })),
  });

  const settlePartClaim = useMutation({
    mutationFn: (body: { id: number; amount: string }) =>
      postJson<Claim>(`${personClaimsPath(sheet, person.id)}/${body.id}/settle-part`, { user, amount: body.amount }),
    onSuccess: async (_c, body) => {
      setSettleOff((m) => ({ ...m, [body.id]: '' }));
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: claimsRootKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: dueKey(sheet) }),
      ]);
    },
    onError: (_e, body) =>
      setRowErrors((errs) => ({
        ...errs,
        [body.id]:
          'That part of the claim cannot be settled: it must split off as the split does and settle as the settle does.',
      })),
  });

  const setDueByClaim = useMutation({
    mutationFn: (body: { id: number; dueBy: string }) =>
      postJson<Claim>(`${personClaimsPath(sheet, person.id)}/${body.id}/due-by`, { user, dueBy: body.dueBy }),
    onSuccess: async (_c, body) => {
      setDueByTo((m) => ({ ...m, [body.id]: '' }));
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: claimsRootKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: dueKey(sheet) }),
      ]);
    },
    onError: (_e, body) =>
      setRowErrors((errs) => ({
        ...errs,
        [body.id]:
          'That claim\'s due-by cannot be set: only a draft, open or pending claim, by a steward, outside a closed period.',
      })),
  });

  const redateClaim = useMutation({
    mutationFn: (body: { id: number; date: string }) =>
      postJson<Claim>(`${personClaimsPath(sheet, person.id)}/${body.id}/redate`, { user, date: body.date }),
    onSuccess: async (_c, body) => {
      setRedateTo((m) => ({ ...m, [body.id]: '' }));
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: claimsRootKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: dueKey(sheet) }),
      ]);
    },
    onError: (_e, body) =>
      setRowErrors((errs) => ({
        ...errs,
        [body.id]:
          'That claim cannot be re-dated: only an open or pending claim, by a steward, outside a closed period and not after its person retires.',
      })),
  });

  const waiveClaim = useMutation({
    mutationFn: (id: number) => postJson<Claim>(`${personClaimsPath(sheet, person.id)}/${id}/waive`, { user }),
    onSuccess: async () => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: claimsRootKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: dueKey(sheet) }),
      ]);
    },
    onError: (_e, id) =>
      setRowErrors((errs) => ({
        ...errs,
        [id]: "That claim's late charge cannot be waived: only by a steward, on an open or pending claim not already waived.",
      })),
  });

  const waive = (id: number) => {
    clearRowError(id);
    waiveClaim.mutate(id);
  };

  const [reviewUser, setReviewUser] = useState<Record<number, string>>({});
  const assignReviewClaim = useMutation({
    mutationFn: (body: { id: number; assignee: string }) =>
      postJson<Claim>(`${personClaimsPath(sheet, person.id)}/${body.id}/assign-review`, { user, assignee: body.assignee }),
    onSuccess: async (_c, body) => {
      setReviewUser((m) => ({ ...m, [body.id]: '' }));
      await queryClient.invalidateQueries({ queryKey: claimsRootKey(sheet) });
    },
    onError: (_e, body) =>
      setRowErrors((errs) => ({
        ...errs,
        [body.id]: "That claim's review cannot be assigned: only by a steward, on a claim in review, to a named user.",
      })),
  });

  const assignReview = (id: number) => {
    clearRowError(id);
    assignReviewClaim.mutate({ id, assignee: reviewUser[id] ?? '' });
  };

  const holdClaim = useMutation({
    mutationFn: (id: number) => postJson<Claim>(`${personClaimsPath(sheet, person.id)}/${id}/hold`, { user }),
    onSuccess: async () => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: claimsRootKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: dueKey(sheet) }),
      ]);
    },
    onError: (_e, id) =>
      setRowErrors((errs) => ({
        ...errs,
        [id]: 'That claim cannot be held or released: only an open or pending claim.',
      })),
  });

  const toggleHold = (id: number) => {
    clearRowError(id);
    holdClaim.mutate(id);
  };

  // A claim's amount changed in its row: the same store edit as the claim form's, keeping the
  // claim's date, note and correction; a refusal shows on the claim.
  const inlineSave = useMutation({
    mutationFn: (body: { claim: Claim; amount: string }) =>
      putJson<Claim>(`${personClaimsPath(sheet, person.id)}/${body.claim.id}`, {
        user,
        amount: body.amount,
        date: body.claim.date,
        note: body.claim.note,
        corrects: body.claim.corrects ?? null,
        ref: body.claim.ref ?? null,
        tags: (body.claim.tags ?? []).join(','),
      }),
    onSuccess: async (_c, body) => {
      setInlineAmount((m) => ({ ...m, [body.claim.id]: '' }));
      if (editing === body.claim.id) reset();
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: claimsRootKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: dueKey(sheet) }),
      ]);
    },
    onError: (e, body) => {
      const why =
        e instanceof HttpError && e.status === 423
          ? 'Only a draft claim can be edited; void it and add a new one.'
          : e instanceof HttpError && e.status === 403
            ? 'You may not edit claims on this sheet.'
            : e instanceof HttpError && e.status === 409
              ? 'That claim cannot be saved now: another user is editing it, or it is in a closed period.'
              : 'That amount cannot be saved on this claim.';
      setRowErrors((errs) => ({ ...errs, [body.claim.id]: why }));
    },
  });

  const saveInline = (c: Claim) => {
    clearRowError(c.id);
    const a = (inlineAmount[c.id] ?? '').trim();
    if (!SIGNED_AMOUNT.test(a)) {
      setRowErrors((errs) => ({ ...errs, [c.id]: 'Type an amount with up to two decimals.' }));
      return;
    }
    const negative = a.startsWith('-') && Number(a) !== 0;
    const corrects = (c.corrects ?? '') !== '';
    if (negative && !corrects) {
      setRowErrors((errs) => ({ ...errs, [c.id]: 'A negative amount is a correction: name the settled claim it corrects.' }));
      return;
    }
    if (!negative && corrects) {
      setRowErrors((errs) => ({ ...errs, [c.id]: 'Only a negative amount corrects a claim.' }));
      return;
    }
    inlineSave.mutate({ claim: c, amount: a });
  };

  const redate = (id: number) => {
    clearRowError(id);
    const d = (redateTo[id] ?? '').trim();
    if (!validDate(d)) {
      setRowErrors((errs) => ({ ...errs, [id]: 'Type the new date of the claim as YYYY-MM-DD.' }));
      return;
    }
    redateClaim.mutate({ id, date: d });
  };

  const setDueBy = (id: number) => {
    clearRowError(id);
    const d = (dueByTo[id] ?? '').trim();
    if (!validDate(d)) {
      setRowErrors((errs) => ({ ...errs, [id]: 'Type the new due-by of the claim as YYYY-MM-DD.' }));
      return;
    }
    setDueByClaim.mutate({ id, dueBy: d });
  };

  const split = (id: number) => {
    clearRowError(id);
    const a = (splitOff[id] ?? '').trim();
    if (!AMOUNT.test(a) || Number(a) <= 0) {
      setRowErrors((errs) => ({ ...errs, [id]: 'Type an amount above 0.00, with up to two decimals, to split off.' }));
      return;
    }
    splitClaim.mutate({ id, amount: a });
  };

  const settlePart = (id: number) => {
    clearRowError(id);
    const a = (settleOff[id] ?? '').trim();
    if (!AMOUNT.test(a) || Number(a) <= 0) {
      setRowErrors((errs) => ({ ...errs, [id]: 'Type an amount above 0.00, with up to two decimals, to settle.' }));
      return;
    }
    settlePartClaim.mutate({ id, amount: a });
  };

  const defer = (id: number) => {
    clearRowError(id);
    const until = (deferTo[id] ?? '').trim();
    if (!validDate(until)) {
      setRowErrors((errs) => ({ ...errs, [id]: 'Type the date to defer the claim until as YYYY-MM-DD.' }));
      return;
    }
    deferClaim.mutate({ id, until });
  };

  const share = (id: number) => {
    clearRowError(id);
    const to = shareWith[id] ?? '';
    const pct = (sharePct[id] ?? '').trim();
    if (to === '') {
      setRowErrors((errs) => ({ ...errs, [id]: 'Choose the person to share the claim with.' }));
      return;
    }
    if (!AMOUNT.test(pct) || Number(pct) <= 0) {
      setRowErrors((errs) => ({ ...errs, [id]: 'Type a share above 0.00, with up to two decimals.' }));
      return;
    }
    shareClaim.mutate({ id, personId: Number(to), share: pct });
  };

  const move = (id: number) => {
    clearRowError(id);
    const to = moveTo[id] ?? '';
    if (to === '') {
      setRowErrors((errs) => ({ ...errs, [id]: 'Choose the person to move the claim to.' }));
      return;
    }
    reassign.mutate({ id, toPersonId: Number(to) });
  };

  const act = (id: number, action: ClaimAction) => {
    clearRowError(id);
    if (action === 'void') {
      const listed = voidReasons.data ?? [];
      const reason = voidWith[id] ?? '';
      if (listed.length > 0 && !listed.includes(reason)) {
        setRowErrors((errs) => ({ ...errs, [id]: 'Choose a reason from the list to void the claim.' }));
        return;
      }
      changeStatus.mutate(reason === '' ? { id, action } : { id, action, reason });
      return;
    }
    if (action === 'settle') {
      const on = (settleOn[id] ?? '').trim();
      if (on !== '' && !/^\d{4}-\d{2}-\d{2}$/.test(on)) {
        setRowErrors((errs) => ({ ...errs, [id]: 'Type the date to settle the claim as of as YYYY-MM-DD.' }));
        return;
      }
      changeStatus.mutate(on === '' ? { id, action } : { id, action, on });
      return;
    }
    changeStatus.mutate({ id, action });
  };

  const reject = (id: number) => {
    clearRowError(id);
    const reason = (reasons[id] ?? '').trim();
    if (reason === '') {
      setRowErrors((errs) => ({ ...errs, [id]: 'Type a reason to reject the claim.' }));
      return;
    }
    changeStatus.mutate({ id, action: 'reject', reason });
  };

  // A save pressed while the editor's lock is still being asked for waits for its answer, so the
  // form is filled (or refused) first and the save is judged on what the editor then holds.
  const [submitQueued, setSubmitQueued] = useState(false);

  const submit = (e: FormEvent) => {
    e.preventDefault();
    if (lock.isPending) {
      setSubmitQueued(true);
      return;
    }
    send();
  };

  const send = () => {
    setError('');
    if (editing !== undefined) clearRowError(editing);
    const a = amount.trim();
    const d = date.trim();
    const k = corrects.trim();
    if (!SIGNED_AMOUNT.test(a)) {
      setError('Type an amount with up to two decimals.');
      return;
    }
    if (k !== '' && !CLAIM_NUMBER.test(k)) {
      setError('Type the number of the settled claim this corrects, or leave it blank.');
      return;
    }
    const negative = a.startsWith('-') && Number(a) !== 0;
    if (negative && k === '') {
      setError('A negative amount is a correction: name the settled claim it corrects.');
      return;
    }
    if (!negative && k !== '') {
      setError('Only a negative amount corrects a claim.');
      return;
    }
    if (d !== '' && !validDate(d)) {
      setError('Type a date as YYYY-MM-DD, or leave it blank for today.');
      return;
    }
    if (!once.take()) return;
    const r = ref.trim();
    save.mutate({
      id: editing,
      amount: a,
      date: d === '' ? null : d,
      note,
      corrects: k === '' ? null : k,
      ref: r === '' ? null : r,
      tags,
    });
  };

  // The fields typed into since the editor was opened: the granted lock fills the others only, so
  // nothing typed while the lock was being asked for is lost.
  const typed = useRef(new Set<(v: string) => void>());

  const fillEditor = (c: Claim, keepTyped = false) => {
    const put = (set: (v: string) => void, v: string) => {
      if (!keepTyped || !typed.current.has(set)) set(v);
    };
    setError('');
    setEditing(c.id);
    put(setAmount, c.amount);
    put(setDate, c.date);
    put(setNote, c.note);
    put(setCorrects, c.corrects ?? '');
    put(setRef, c.ref ?? '');
    put(setTags, (c.tags ?? []).join(', '));
  };

  // The edit button locks the claim for this user against everyone else; a refusal (not a draft, in
  // a closed period, locked by another user, or a viewer) shows on the claim and opens nothing.
  const lock = useMutation({
    mutationFn: (c: Claim) => postJson<Claim>(`${personClaimsPath(sheet, person.id)}/${c.id}/lock`, { user }),
    onSuccess: async (locked) => {
      fillEditor(locked, true);
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheet) });
    },
    onError: (e, c) => {
      const why =
        e instanceof HttpError && e.status === 423
          ? 'Only a draft claim can be edited; void it and add a new one.'
          : e instanceof HttpError && e.status === 403
            ? 'You may not edit claims on this sheet.'
            : 'That claim cannot be edited now: it is in a closed period, or another user is editing it.';
      setRowErrors((errs) => ({ ...errs, [c.id]: why }));
    },
  });

  useEffect(() => {
    if (submitQueued && !lock.isPending) {
      setSubmitQueued(false);
      send();
    }
  });

  const unlock = useMutation({
    mutationFn: (id: number) => postJson<Claim>(`${personClaimsPath(sheet, person.id)}/${id}/unlock`, { user }),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheet) });
    },
  });

  const openEditor = (c: Claim) => {
    clearRowError(c.id);
    // The form targets this claim at once (so it never adds a new claim meanwhile), but fills with
    // the claim's values only once the lock is granted; a refused one leaves it targeted and
    // empty, so a save is refused by the store too, until the editor is cancelled.
    setError('');
    typed.current = new Set();
    setEditing(c.id);
    setAmount('');
    setDate('');
    setNote('');
    setCorrects('');
    setRef('');
    setTags('');
    lock.mutate(c);
  };

  const cancelEditor = (id: number) => {
    clearRowError(id);
    reset();
    unlock.mutate(id);
  };

  // A claim this user still holds open (from before a re-load) comes back with its editor open.
  const restored = useRef(false);
  useEffect(() => {
    if (restored.current || !claims.data || claims.isFetching) return;
    restored.current = true;
    const held = claims.data.find((c) => c.personId === person.id && c.lockedBy === user);
    if (held && editing === undefined) fillEditor(held);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [claims.data, claims.isFetching]);

  // Adding a claim from a template: a DRAFT with the template's amount and note as they stand now,
  // dated as a claim given no date; a refusal shows on the claim form.
  const templates = useTemplates(sheet);
  const [template, setTemplate] = useState('');
  const fromTemplateOnce = useSubmitOnce();
  const fromTemplate = useMutation({
    onSettled: fromTemplateOnce.release,
    mutationFn: (name: string) => postJson<Claim>(`${personClaimsPath(sheet, person.id)}/from-template`, { user, template: name }),
    onSuccess: async () => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: claimsRootKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: dueKey(sheet) }),
      ]);
    },
    onError: () => setError('A claim could not be added from that template.'),
  });
  const addFromTemplate = () => {
    setError('');
    const name = template !== '' ? template : (templates.data?.[0]?.name ?? '');
    if (name === '') {
      setError('Choose a template.');
      return;
    }
    if (!fromTemplateOnce.take()) return;
    fromTemplate.mutate(name);
  };

  const field = (set: (v: string) => void) => (e: { target: { value: string } }) => {
    typed.current.add(set);
    set(e.target.value);
    setError('');
    if (editing !== undefined) clearRowError(editing);
  };

  return (
    <td>
      <ul data-testid="claim-list">
        {mine.map((c) => (
          <li key={c.id} data-testid={`claim-row-${c.id}`}>
            <input
              type="checkbox"
              data-testid="claim-select"
              aria-label="Select claim"
              checked={selected.has(c.id)}
              onChange={(e) => setClaimSelected(c.id, e.target.checked)}
            />{' '}
            <span data-testid="claim-number">{c.number ?? ''}</span>{' '}
            <span data-testid="claim-amount">{c.amount}</span>{' '}
            <span data-testid="claim-date">{c.date}</span>{' '}
            <span data-testid="claim-note" style={{ whiteSpace: 'pre' }}>
              {c.note}
            </span>{' '}
            <span data-testid="claim-period">{periodOf(periods.data, c.dueBy)?.name ?? ''}</span>{' '}
            <span data-testid="claim-due">{dues.data?.claims[c.id] ?? ''}</span>{' '}
            <span data-testid="claim-policy">{c.policy ?? ''}</span>{' '}
            <span data-testid="claim-corrects">{c.corrects ?? ''}</span>{' '}
            <span data-testid="claim-ref">{c.ref ?? ''}</span>{' '}
            <span data-testid="claim-tags">{(c.tags ?? []).join(', ')}</span>{' '}
            <span data-testid="claim-status">{c.status}</span>{' '}
            <span data-testid="claim-opened-by">{c.openedBy ?? ''}</span>{' '}
            <span data-testid="claim-stated">{c.stated ? 'yes' : 'no'}</span>{' '}
            <span data-testid="claim-due-by">{dues.data?.claimOverdue[c.id]?.dueBy ?? ''}</span>{' '}
            <span data-testid="claim-overdue">
              {dues.data?.claimOverdue[c.id] ? (dues.data.claimOverdue[c.id].overdue ? 'yes' : 'no') : ''}
            </span>{' '}
            <span data-testid="claim-shares">
              {(c.shares ?? []).map((h) => `${h.name} ${h.share}`).join(', ')}
            </span>{' '}
            <span data-testid="claim-deferred">{c.deferred ? 'yes' : 'no'}</span>{' '}
            <span data-testid="claim-deferred-until">{c.deferredUntil ?? ''}</span>{' '}
            <span data-testid="claim-proofs">{c.proofs ?? 0}</span>{' '}
            (receipts <span data-testid="claim-proofs-receipt">{c.proofsReceipt ?? 0}</span>, photos{' '}
            <span data-testid="claim-proofs-photo">{c.proofsPhoto ?? 0}</span>){' '}
            <span data-testid="claim-split-from">{c.splitFrom ?? ''}</span>{' '}
            <span data-testid="claim-late-entry">{c.lateEntry ? 'yes' : 'no'}</span>{' '}
            <span data-testid="claim-waived">{c.waived ? 'yes' : 'no'}</span>{' '}
            held <span data-testid="claim-held">{c.held ? 'yes' : 'no'}</span>{' '}
            <span data-testid="claim-review-late">{c.reviewLate ? 'yes' : 'no'}</span>{' '}
            <span data-testid="claim-pending-late">{c.pendingLate ? 'yes' : 'no'}</span>{' '}
            review by <span data-testid="claim-review-assigned">{c.reviewAssignee ?? ''}</span>{' '}
            <span data-testid="claim-reminded">{c.remindedOn ?? ''}</span>{' '}
            <span data-testid="claim-batch">{c.batch ?? ''}</span>{' '}
            <button type="button" data-testid="claim-remind" disabled={reminder.isPending} onClick={() => remind(c.id)}>
              Remind
            </button>{' '}
            <select
              data-testid="claim-proof-kind"
              aria-label="Proof kind"
              value={proofKinds[c.id] ?? ''}
              onChange={(e) => {
                const kind = e.target.value;
                clearRowError(c.id);
                setProofKinds((was) => ({ ...was, [c.id]: kind }));
              }}
            >
              <option value="">(receipt)</option>
              <option value="receipt">receipt</option>
              <option value="photo">photo</option>
            </select>{' '}
            <button type="button" data-testid="claim-proof" disabled={proof.isPending} onClick={() => addProof(c.id)}>
              Add proof
            </button>{' '}
            <ol data-testid="claim-lines">
              {(c.lines ?? []).map((l, i) => (
                <li key={i} data-testid="claim-lines-line">
                  {`${l.label} ${l.qty} x ${l.unit}`}
                </li>
              ))}
            </ol>{' '}
            <input
              data-testid="claim-line-label"
              placeholder="Line label"
              value={lineDraft[c.id]?.label ?? ''}
              onChange={(e) => setLineField(c.id, 'label', e.target.value)}
            />{' '}
            <input
              data-testid="claim-line-qty"
              placeholder="Qty"
              inputMode="numeric"
              value={lineDraft[c.id]?.qty ?? ''}
              onChange={(e) => setLineField(c.id, 'qty', e.target.value)}
            />{' '}
            <input
              data-testid="claim-line-unit"
              placeholder="Unit amount"
              inputMode="decimal"
              value={lineDraft[c.id]?.unit ?? ''}
              onChange={(e) => setLineField(c.id, 'unit', e.target.value)}
            />{' '}
            <button type="button" data-testid="claim-line-add" disabled={liner.isPending} onClick={() => addLine(c.id)}>
              Add line
            </button>{' '}
            <ol data-testid="claim-comments">
              {(c.comments ?? []).map((m, i) => (
                <li key={i} data-testid="claim-comments-line">
                  {`${m.by} on ${m.on}: ${m.text}`}
                </li>
              ))}
            </ol>{' '}
            <input
              data-testid="claim-comment-text"
              placeholder="Comment"
              value={commentText[c.id] ?? ''}
              onChange={(e) => {
                const v = e.target.value;
                setCommentText((m) => ({ ...m, [c.id]: v }));
                clearRowError(c.id);
              }}
            />{' '}
            <button
              type="button"
              data-testid="claim-comment-add"
              disabled={commenter.isPending}
              onClick={() => addComment(c.id)}
            >
              Comment
            </button>{' '}
            <button type="button" data-testid="claim-timeline" onClick={() => showTimeline(c.id)}>
              Timeline
            </button>{' '}
            <ol data-testid="claim-timeline-lines">
              {(timelines[c.id] ?? []).map((line, i) => (
                <li key={i} data-testid="claim-timeline-line">
                  {line}
                </li>
              ))}
            </ol>{' '}
            <ol data-testid="claim-log">
              {(c.log ?? []).map((l, i) => (
                <li key={i} data-testid="claim-log-line">
                  {`${l.status} by ${l.by} on ${l.on} due=${l.due}`}
                </li>
              ))}
            </ol>{' '}
            {ACTIONS.map(([action, label]) => (
              <span key={action}>
                <button
                  type="button"
                  data-testid={`claim-${action}`}
                  disabled={changeStatus.isPending}
                  onClick={() => act(c.id, action)}
                >
                  {label}
                </button>{' '}
                {action === 'settle' && (
                  <>
                    <input
                      data-testid="claim-settle-date"
                      placeholder="As of YYYY-MM-DD"
                      aria-label="Settle as of"
                      value={settleOn[c.id] ?? ''}
                      onChange={(e) => {
                        const v = e.target.value;
                        setSettleOn((m) => ({ ...m, [c.id]: v }));
                        clearRowError(c.id);
                      }}
                    />{' '}
                  </>
                )}
              </span>
            ))}
            <select
              data-testid="claim-void-reason"
              aria-label="Void reason"
              value={voidWith[c.id] ?? ''}
              onChange={(e) => {
                const v = e.target.value;
                setVoidWith((r) => ({ ...r, [c.id]: v }));
                clearRowError(c.id);
              }}
            >
              <option value="">Void reason…</option>
              {(voidReasons.data ?? []).map((r) => (
                <option key={r} value={r}>
                  {r}
                </option>
              ))}
            </select>{' '}
            <input
              data-testid="claim-reject-reason"
              placeholder="Reason"
              aria-label="Reject reason"
              value={reasons[c.id] ?? ''}
              onChange={(e) => {
                const v = e.target.value;
                setReasons((r) => ({ ...r, [c.id]: v }));
                clearRowError(c.id);
              }}
            />{' '}
            <button
              type="button"
              data-testid="claim-reject"
              disabled={changeStatus.isPending}
              onClick={() => reject(c.id)}
            >
              Reject
            </button>{' '}
            <select
              data-testid="claim-share-select"
              aria-label="Share claim with"
              value={shareWith[c.id] ?? ''}
              onChange={(e) => {
                const v = e.target.value;
                setShareWith((m) => ({ ...m, [c.id]: v }));
                clearRowError(c.id);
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
              placeholder="Share %"
              aria-label="Share percent"
              value={sharePct[c.id] ?? ''}
              onChange={(e) => {
                const v = e.target.value;
                setSharePct((m) => ({ ...m, [c.id]: v }));
                clearRowError(c.id);
              }}
            />{' '}
            <button
              type="button"
              data-testid="claim-share-add"
              disabled={shareClaim.isPending}
              onClick={() => share(c.id)}
            >
              Share
            </button>{' '}
            <input
              data-testid="claim-defer-date"
              placeholder="Defer until YYYY-MM-DD"
              aria-label="Defer until"
              value={deferTo[c.id] ?? ''}
              onChange={(e) => {
                const v = e.target.value;
                setDeferTo((m) => ({ ...m, [c.id]: v }));
                clearRowError(c.id);
              }}
            />{' '}
            <button
              type="button"
              data-testid="claim-defer"
              disabled={deferClaim.isPending}
              onClick={() => defer(c.id)}
            >
              Defer
            </button>{' '}
            <input
              data-testid="claim-split-amount"
              placeholder="Split off amount"
              aria-label="Amount to split off"
              value={splitOff[c.id] ?? ''}
              onChange={(e) => {
                const v = e.target.value;
                setSplitOff((m) => ({ ...m, [c.id]: v }));
                clearRowError(c.id);
              }}
            />{' '}
            <button
              type="button"
              data-testid="claim-split"
              disabled={splitClaim.isPending}
              onClick={() => split(c.id)}
            >
              Split
            </button>{' '}
            <input
              data-testid="claim-settle-part-amount"
              placeholder="Part to settle"
              aria-label="Amount to settle now"
              value={settleOff[c.id] ?? ''}
              onChange={(e) => {
                const v = e.target.value;
                setSettleOff((m) => ({ ...m, [c.id]: v }));
                clearRowError(c.id);
              }}
            />{' '}
            <button
              type="button"
              data-testid="claim-settle-part"
              disabled={settlePartClaim.isPending}
              onClick={() => settlePart(c.id)}
            >
              Settle part
            </button>{' '}
            <input
              data-testid="claim-date-new"
              placeholder="New date YYYY-MM-DD"
              aria-label="New date"
              value={redateTo[c.id] ?? ''}
              onChange={(e) => {
                const v = e.target.value;
                setRedateTo((m) => ({ ...m, [c.id]: v }));
                clearRowError(c.id);
              }}
            />{' '}
            <button
              type="button"
              data-testid="claim-redate"
              disabled={redateClaim.isPending}
              onClick={() => redate(c.id)}
            >
              Re-date
            </button>{' '}
            <input
              data-testid="claim-due-by-new"
              placeholder="Due-by YYYY-MM-DD"
              aria-label="New due-by"
              value={dueByTo[c.id] ?? ''}
              onChange={(e) => {
                const v = e.target.value;
                setDueByTo((m) => ({ ...m, [c.id]: v }));
                clearRowError(c.id);
              }}
            />{' '}
            <button
              type="button"
              data-testid="claim-set-due-by"
              disabled={setDueByClaim.isPending}
              onClick={() => setDueBy(c.id)}
            >
              Set due-by
            </button>{' '}
            <input
              data-testid="claim-review-user"
              placeholder="Reviewer"
              aria-label="Assign review to"
              value={reviewUser[c.id] ?? ''}
              onChange={(e) => {
                const v = e.target.value;
                setReviewUser((m) => ({ ...m, [c.id]: v }));
                clearRowError(c.id);
              }}
            />{' '}
            <button
              type="button"
              data-testid="claim-review-assign"
              disabled={assignReviewClaim.isPending}
              onClick={() => assignReview(c.id)}
            >
              Assign review
            </button>{' '}
            <button type="button" data-testid="claim-waive" disabled={waiveClaim.isPending} onClick={() => waive(c.id)}>
              Waive late charge
            </button>{' '}
            <button type="button" data-testid="claim-hold" disabled={holdClaim.isPending} onClick={() => toggleHold(c.id)}>
              {c.held ? 'Release' : 'Hold'}
            </button>{' '}
            <select
              data-testid="claim-reassign-to"
              aria-label="Move claim to"
              value={moveTo[c.id] ?? ''}
              onChange={(e) => {
                const v = e.target.value;
                setMoveTo((m) => ({ ...m, [c.id]: v }));
                clearRowError(c.id);
              }}
            >
              <option value="">Move to…</option>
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
              onClick={() => move(c.id)}
            >
              Move
            </button>{' '}
            <button type="button" data-testid="claim-edit" disabled={lock.isPending} onClick={() => openEditor(c)}>
              Edit
            </button>{' '}
            <input
              data-testid="claim-inline-amount"
              placeholder="Amount"
              aria-label="New amount"
              value={inlineAmount[c.id] ?? ''}
              onChange={(e) => {
                const v = e.target.value;
                setInlineAmount((m) => ({ ...m, [c.id]: v }));
                clearRowError(c.id);
              }}
            />{' '}
            <button
              type="button"
              data-testid="claim-inline-save"
              disabled={inlineSave.isPending}
              onClick={() => saveInline(c)}
            >
              Save amount
            </button>
            {editing === c.id && (
              <>
                {' '}
                <button type="button" data-testid="claim-cancel" onClick={() => cancelEditor(c.id)}>
                  Cancel
                </button>
              </>
            )}
            {rowErrors[c.id] && (
              <p role="alert" data-testid="claim-error">
                {rowErrors[c.id]}
              </p>
            )}
          </li>
        ))}
      </ul>
      <form onSubmit={submit} data-testid="claim-form">
        <input data-testid="claim-form-amount" placeholder="Amount" value={amount} onChange={field(setAmount)} />{' '}
        <input data-testid="claim-form-date" placeholder="YYYY-MM-DD" value={date} onChange={field(setDate)} />{' '}
        <input data-testid="claim-form-note" placeholder="Note" value={note} onChange={field(setNote)} />{' '}
        <input
          data-testid="claim-form-corrects"
          placeholder="Corrects no."
          value={corrects}
          onChange={field(setCorrects)}
        />{' '}
        <input data-testid="claim-form-ref" placeholder="Reference" value={ref} onChange={field(setRef)} />{' '}
        <input data-testid="claim-form-tags" placeholder="Tags, comma separated" value={tags} onChange={field(setTags)} />{' '}
        <button type="submit" data-testid="claim-form-submit" disabled={save.isPending}>
          {editing === undefined ? 'Add claim' : 'Save claim'}
        </button>
        {error && (
          <p role="alert" data-testid="claim-form-error">
            {error}
          </p>
        )}
      </form>
      <div data-testid="claim-template">
        <select
          data-testid="claim-template-select"
          value={template}
          onChange={(e) => {
            setTemplate(e.target.value);
            setError('');
          }}
        >
          {(templates.data ?? []).length === 0 && <option value="">No templates</option>}
          {(templates.data ?? []).map((t) => (
            <option key={t.name} value={t.name}>
              {t.name}
            </option>
          ))}
        </select>{' '}
        <button type="button" data-testid="claim-template-add" disabled={fromTemplate.isPending} onClick={addFromTemplate}>
          Add from template
        </button>
      </div>
    </td>
  );
}

export const contributions = [
  PersonColumns.fill({ order: 10, Component: () => <th>Claimed</th> }),
  PersonColumns.fill({ order: 20, Component: () => <th>Claims</th> }),
  PersonCells.fill({ order: 10, Component: ClaimedCell }),
  PersonCells.fill({ order: 20, Component: ClaimsCell }),
];
