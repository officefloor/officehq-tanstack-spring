import { useEffect, useRef, useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { HttpError, postJson, putJson } from '../../api/http';
import { useSingleFlightMutation } from '../../api/useSingleFlightMutation';
import { PersonCells, PersonHead } from '../../slots/defs/personRow';
import { useColumnShown } from '../people/columns';
import { gradeOn, holdsOf, retiredAround, usePeople, type Grade, type PersonView } from '../people/usePeople';
import { claimed, claimsKey, isBound, isPendingLate, isReviewLate, commentLine, lineLine, logLine, sharesLine, tagsKey, useClaims, type ClaimView } from './useClaims';
import { claimDue, useLate, useRates, type RateView } from '../rates/useRates';
import { periodOf, usePeriods } from '../periods/usePeriods';
import { useSheetRealToday, useSheetToday } from '../sheet/useSheet';
import { policyVersionOn, useDelegations, useRoles, useSettings } from '../access/useAccess';
import { dueBy, isOverdue } from './overdue';
import { useClaimSelection } from './useClaimSelection';
import { useVoidReasons } from '../voidReasons/useVoidReasons';
import { useTemplates } from '../templates/useTemplates';
import { ClaimTimeline } from './ClaimTimeline';

type Fields = { amount: string; date: string; note: string; corrects: string; ref: string; tags: string };
const EMPTY: Fields = { amount: '', date: '', note: '', corrects: '', ref: '', tags: '' };
const AMOUNT = /^-?\d+(\.\d{1,2})?$/;
// A claim number: sheet-wide, within its fiscal year (`FY2026-3`; an older one a whole number of 1 or more), or within a period (`P1-2`, `X-1`).
const NUMBER = /^(0*[1-9]\d*|\S+-\d+)$/;

/** Why the server refused a claim for its correction, or undefined when that is not why: a
 *  negative amount must name a settled claim of the same person, and only it may name one. */
function correctionRefusal(f: Fields): string | undefined {
  const negative = f.amount.trim().startsWith('-') && !/^-0*(\.0*)?$/.test(f.amount.trim());
  if (negative && f.corrects.trim() === '') return 'A negative amount is a correction: name the number of the settled claim it corrects.';
  if (negative) return `Claim ${f.corrects.trim()} is not a settled claim of this person, so it cannot be corrected.`;
  if (f.corrects.trim() !== '') return 'Only a correction (a negative amount) names a claim it corrects.';
  return undefined;
}

/** Whether another claim on the sheet than `self` carries the reference, compared without regard to case. */
function refInUse(claims: ClaimView[], ref: string, self: number | undefined): boolean {
  const r = ref.trim().toLowerCase();
  return r !== '' && claims.some((c) => c.id !== self && (c.ref ?? '').toLowerCase() === r);
}

function ClaimsHead({ user }: { sheetId: string; user: string }) {
  const showClaimed = useColumnShown(user, 'claimed');
  return (
    <>
      {showClaimed && <th>Claimed</th>}
      <th>Claims</th>
    </>
  );
}

// A person's claims: their claimed total, a form that adds a claim (or saves the one whose editor
// is open), and their claims, newest first.
function PersonClaims({ sheetId, user, person }: { sheetId: string; user: string; person: PersonView }) {
  const showClaimed = useColumnShown(user, 'claimed');
  const all = useClaims(sheetId);
  const mine = (all.data ?? []).filter((c) => c.personId === person.id);
  const rates = useRates(sheetId);
  const periods = usePeriods(sheetId);
  const today = useSheetToday(sheetId);
  const realToday = useSheetRealToday(sheetId);
  const settings = useSettings(sheetId);
  const [fields, setFields] = useState<Fields>(EMPTY);
  const [editing, setEditing] = useState<number | undefined>(undefined);
  const queryClient = useQueryClient();
  const sheet = `/api/sheets/${encodeURIComponent(sheetId)}`;
  // The date a blank date field stands for.
  const blankDate = editing === undefined ? settings.data?.entryDate ?? realToday : realToday;

  const save = useSingleFlightMutation({
    mutationFn: ({ id, f }: { id: number | undefined; f: Fields }) => {
      // A blank date takes the sheet's entry date (else its today) for a new claim, the sheet's today
      // for an edit; decided by the server.
      const corrects = f.corrects.trim();
      const body = { amount: f.amount.trim(), date: f.date.trim() || null, note: f.note,
        corrects: corrects === '' ? null : corrects, ref: f.ref.trim() === '' ? null : f.ref.trim(),
        tags: f.tags.trim() === '' ? null : f.tags, user };
      if (!AMOUNT.test(body.amount)) return Promise.reject(new Error('invalid amount'));
      if (corrects !== '' && !NUMBER.test(corrects)) return Promise.reject(new Error('invalid number'));
      return id === undefined
        ? postJson<ClaimView>(`${sheet}/people/${person.id}/claims`, body)
        : putJson<ClaimView>(`${sheet}/claims/${id}`, body);
    },
    onSuccess: async () => {
      setFields(EMPTY);
      setEditing(undefined);
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
        queryClient.invalidateQueries({ queryKey: tagsKey(sheetId) }),
      ]);
    },
    // An edit refused because the claim has lines (its amount is their total) cannot be saved however
    // it is retyped: the editor closes and releases its lock, so the form is back to adding a claim. The
    // error stays shown until the form is changed or submitted again.
    onError: (err, { id }) => {
      if (id === undefined || !(err instanceof HttpError && err.status === 422)) return;
      void unlock(id);
      setFields(EMPTY);
      setEditing(undefined);
    },
  });

  // A template's button adds a DRAFT claim with the template's amount and note as the store holds them
  // now, dated as a claim with no date, under every rule of the claim form; a refusal is shown as the
  // claim form's error.
  const templates = useTemplates(sheetId);
  const [template, setTemplate] = useState('');
  const fromTemplate = useSingleFlightMutation({
    mutationFn: (name: string) => {
      if (name === '') return Promise.reject(new Error('no template'));
      return postJson<ClaimView>(`${sheet}/people/${person.id}/claims/from-template`, { template: name, user });
    },
    onSettled: () => Promise.all([
      queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
      queryClient.invalidateQueries({ queryKey: tagsKey(sheetId) }),
    ]),
  });

  const change = (f: Partial<Fields>) => {
    setFields((prev) => ({ ...prev, ...f }));
    save.reset();
    fromTemplate.reset();
  };

  const openEditor = (c: ClaimView) => {
    save.reset();
    setFields({ amount: c.amount, date: c.date, note: c.note, corrects: c.corrects === null ? '' : String(c.corrects),
      ref: c.ref ?? '', tags: c.tags ?? '' });
    setEditing(c.id);
  };

  // Cancelling the editor releases the lock its edit button took on the claim.
  const unlock = (id: number) =>
    postJson<ClaimView>(`${sheet}/claims/${id}/unlock`, { user })
      .catch(() => undefined)
      .then(() => queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }));

  const cancel = () => {
    save.reset();
    if (editing !== undefined) void unlock(editing);
    setFields(EMPTY);
    setEditing(undefined);
  };

  // The edit button opens the claim's editor at once and asks for its lock (see ClaimRow); opening
  // another claim's editor in this form releases the lock on the one it replaces.
  const edit = (c: ClaimView) => {
    if (editing !== undefined && editing !== c.id) void unlock(editing);
    openEditor(c);
  };

  // The server refused the lock: the editor it opened closes again, holding nothing.
  const lockRefused = (id: number) => {
    if (editing !== id) return;
    save.reset();
    setFields(EMPTY);
    setEditing(undefined);
  };

  // A lock this user holds outlives the screen (re-loading the sheet): the editor it belongs to is
  // shown open again, once, when the person's claims are first on screen.
  const restored = useRef(false);
  useEffect(() => {
    if (restored.current || all.data === undefined) return;
    restored.current = true;
    const held = mine.find((c) => c.lockedBy === user && c.status === 'DRAFT');
    if (held !== undefined && editing === undefined) openEditor(held);
  });

  return (
    <>
      {showClaimed && <td data-testid="person-claimed">{claimed(mine, holdsOf([person]))}</td>}
      <td>
        <form
          data-testid="claim-form"
          onSubmit={(e) => {
            e.preventDefault();
            save.reset();
            fromTemplate.reset();
            save.mutate({ id: editing, f: fields });
          }}
        >
          <input
            data-testid="claim-form-amount"
            aria-label="Amount"
            placeholder="Amount"
            inputMode="decimal"
            value={fields.amount}
            onChange={(e) => change({ amount: e.target.value })}
          />{' '}
          <input
            type="date"
            data-testid="claim-form-date"
            aria-label="Date"
            value={fields.date}
            onChange={(e) => change({ date: e.target.value })}
          />{' '}
          <input
            data-testid="claim-form-note"
            aria-label="Note"
            placeholder="Note"
            value={fields.note}
            onChange={(e) => change({ note: e.target.value })}
          />{' '}
          <input
            data-testid="claim-form-corrects"
            aria-label="Corrects claim number"
            placeholder="Corrects #"
            inputMode="numeric"
            value={fields.corrects}
            onChange={(e) => change({ corrects: e.target.value })}
          />{' '}
          <input
            data-testid="claim-form-ref"
            aria-label="External reference"
            placeholder="Reference"
            value={fields.ref}
            onChange={(e) => change({ ref: e.target.value })}
          />{' '}
          <input
            data-testid="claim-form-tags"
            aria-label="Tags, comma separated"
            placeholder="Tags (a, b)"
            value={fields.tags}
            onChange={(e) => change({ tags: e.target.value })}
          />{' '}
          <button type="submit" data-testid="claim-form-submit" disabled={save.isPending}>
            {editing === undefined ? 'Add claim' : 'Save claim'}
          </button>
          {save.isError && (
            <p role="alert" data-testid="claim-form-error">
              {save.error instanceof HttpError && save.error.status === 423
                ? 'This claim is being edited by another user; cancel and try again once they have saved or cancelled.'
                : save.error instanceof HttpError && save.error.status === 422
                ? 'A claim with lines has their total as its amount; add a line to change it.'
                : save.error instanceof HttpError && save.error.status === 409
                ? refInUse(all.data ?? [], fields.ref, editing)
                  ? `The reference ${fields.ref.trim()} is already used on this sheet.`
                  : retiredAround(person, fields.date.trim() || blankDate) !== null
                  ? `No claim can be dated after ${person.name} retired (${retiredAround(person, fields.date.trim() || blankDate)}).`
                  : editing !== undefined && mine.find((c) => c.id === editing)?.status !== 'DRAFT'
                    ? 'Only a draft claim can be edited; void it and add a new one.'
                    : editing !== undefined && periodOf(periods.data, mine.find((c) => c.id === editing)?.dueBy ?? '')?.closed
                      ? 'No claim due inside a closed period can be edited.'
                      : correctionRefusal(fields) ?? 'No claim due inside a closed period can be added or edited.'
                : save.error instanceof Error && save.error.message === 'invalid number'
                  ? 'The claim corrected is named by its number: a whole number, or a period number such as P1-2.'
                  : 'A claim needs an amount with at most two decimals; a negative one is a correction.'}
            </p>
          )}
          {!save.isError && fromTemplate.isError && (
            <p role="alert" data-testid="claim-form-error">
              {fromTemplate.error instanceof HttpError && fromTemplate.error.status === 409
                ? retiredAround(person, blankDate) !== null
                  ? `No claim can be dated after ${person.name} retired (${retiredAround(person, blankDate)}).`
                  : 'No claim due inside a closed period can be added.'
                : fromTemplate.error instanceof HttpError && fromTemplate.error.status !== 404
                  ? 'This claim cannot be added from the template.'
                  : 'Choose a template of this sheet to add a claim from.'}
            </p>
          )}
        </form>
        <span data-testid="claim-template">
          <select
            data-testid="claim-template-select"
            aria-label="Claim template"
            value={template}
            onChange={(e) => {
              setTemplate(e.target.value);
              fromTemplate.reset();
            }}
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
            onClick={() => {
              save.reset();
              fromTemplate.reset();
              fromTemplate.mutate(template);
            }}
          >
            Add from template
          </button>
        </span>
        <ul data-testid="claim-list">
          {mine.map((c) => (
            <ClaimRow
              key={c.id}
              sheetId={sheetId}
              user={user}
              claim={c}
              rates={rates.data}
              grade={gradeOn(person, c.date)}
              editing={editing === c.id}
              onEdit={edit}
              onCancel={cancel}
              onLockRefused={() => lockRefused(c.id)}
            />
          ))}
        </ul>
      </td>
    </>
  );
}

type StatusAction = 'open' | 'settle' | 'void' | 'approve' | 'reject' | 'resettle' | 'delete' | 'restore' | 'review';

const DONE: Record<StatusAction, string> = {
  open: 'opened', settle: 'settled', void: 'voided', approve: 'approved', reject: 'rejected', resettle: 're-settled',
  delete: 'deleted', restore: 'restored', review: 'reviewed',
};

// One claim: its fields, its status, and the buttons that edit it or change its status. A clerk's
// settle of a claim above the clerk limit leaves it PENDING, for a steward (not its opener) to approve
// or to reject with a reason (the reject-reason field, cleared once the rejection goes through). A claim
// opened with its due above the review threshold waits in REVIEW, unnumbered, until a steward's review
// opens it. A status
// change the claim's status does not allow is refused by the server and shown as the row's error,
// which goes as soon as the next action on the row is taken. Only a draft can be edited: Edit on
// any other claim shows the row's error instead of opening the editor.
function ClaimRow({
  sheetId,
  user,
  claim: c,
  rates,
  grade,
  editing,
  onEdit,
  onCancel,
  onLockRefused,
}: {
  sheetId: string;
  user: string;
  claim: ClaimView;
  rates: RateView[] | undefined;
  grade: Grade;
  editing: boolean;
  onEdit: (c: ClaimView) => void;
  onCancel: () => void;
  onLockRefused: () => void;
}) {
  const queryClient = useQueryClient();
  const periods = usePeriods(sheetId);
  const settings = useSettings(sheetId);
  const today = useSheetToday(sheetId);
  const late = useLate(sheetId);
  const selection = useClaimSelection(sheetId);
  const [reason, setReason] = useState('');
  // While the sheet's list of void reasons is not empty, a void needs one chosen from it.
  const voidReasons = useVoidReasons(sheetId).data ?? [];
  const [voidReason, setVoidReason] = useState('');
  // Settle as of a date (blank: as of the sheet's today): the due frozen is the claim's due as the
  // as-of view showed it at the end of that day.
  const [settleOn, setSettleOn] = useState('');
  const status = useSingleFlightMutation({
    mutationFn: (action: StatusAction) => {
      if (action === 'reject' && reason.trim() === '') return Promise.reject(new Error('no reason'));
      if (action === 'void' && voidReasons.length > 0 && voidReason === '') {
        return Promise.reject(new Error('no void reason'));
      }
      return postJson<ClaimView>(`/api/sheets/${encodeURIComponent(sheetId)}/claims/${c.id}/${action}`,
        action === 'reject' ? { user, reason: reason.trim() }
          : action === 'void' ? { user, reason: voidReason === '' ? null : voidReason }
          : action === 'settle' ? { user, on: settleOn.trim() === '' ? null : settleOn.trim() }
          : { user });
    },
    onSuccess: (_data, action) => {
      if (action === 'reject') setReason('');
      if (action === 'void') setVoidReason('');
      if (action === 'settle') setSettleOn('');
    },
    onSettled: () => queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
  });
  // A steward moves a DRAFT, OPEN or PENDING claim to another person (picked by name); it is then
  // listed first under them. Any other move is refused by the server and shown as the row's error.
  const people = usePeople(sheetId);
  const others = (people.data ?? []).filter((p) => p.id !== c.personId);
  const [moveTo, setMoveTo] = useState('');
  const move = useSingleFlightMutation({
    mutationFn: (personId: string) => {
      if (personId === '') return Promise.reject(new Error('no person'));
      return postJson<ClaimView>(`/api/sheets/${encodeURIComponent(sheetId)}/claims/${c.id}/reassign`,
        { personId: Number(personId), user });
    },
    onSettled: () => queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
  });
  // An OPEN claim is deferred until a date after the sheet's today; any other deferral is refused by
  // the server and shown as the row's error, which goes when the date is changed or the next action is taken.
  const [deferTo, setDeferTo] = useState('');
  const defer = useSingleFlightMutation({
    mutationFn: (until: string) => {
      if (until === '') return Promise.reject(new Error('no date'));
      return postJson<ClaimView>(`/api/sheets/${encodeURIComponent(sheetId)}/claims/${c.id}/defer`, { until, user });
    },
    onSettled: () => queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
  });
  // A steward waives an OPEN or PENDING claim's late charge; anyone else, any other status, or a claim
  // already waived is refused by the server and shown as the row's error.
  const waive = useSingleFlightMutation({
    mutationFn: () => postJson<ClaimView>(`/api/sheets/${encodeURIComponent(sheetId)}/claims/${c.id}/waive`, { user }),
    onSettled: () => queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
  });
  // A steward assigns a REVIEW claim's review to a user; a blank user, any other status or anyone else
  // is refused by the server and shown as the row's error, which goes when the user is changed or the
  // next action on the row is taken.
  const [assignTo, setAssignTo] = useState('');
  const assign = useSingleFlightMutation({
    mutationFn: (assignee: string) =>
      postJson<ClaimView>(`/api/sheets/${encodeURIComponent(sheetId)}/claims/${c.id}/assign-review`, { assignee, user }),
    onSettled: () => queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
  });
  // An OPEN or PENDING claim is held, or released when held; any other status is refused by the server
  // and shown as the row's error, which goes when the next action on the row is taken.
  const hold = useSingleFlightMutation({
    mutationFn: () => postJson<ClaimView>(`/api/sheets/${encodeURIComponent(sheetId)}/claims/${c.id}/hold`, { user }),
    onSettled: () => queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
  });
  // A proof raises the claim's proofs count by one, and that of its kind (receipt or photo; a receipt
  // when none is chosen); refused (the row's error) for a SETTLED or VOID claim and for one in a closed
  // period. The kind goes back to none once the proof is added.
  const [proofKind, setProofKind] = useState('');
  const proof = useSingleFlightMutation({
    mutationFn: (kind: string) =>
      postJson<ClaimView>(`/api/sheets/${encodeURIComponent(sheetId)}/claims/${c.id}/proof`, { user, kind: kind === '' ? null : kind }),
    onSuccess: () => setProofKind(''),
    onSettled: () => queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
  });
  // An OPEN or PENDING claim is reminded once per sheet-today; any other reminder is refused by the
  // server and shown as the row's error, which goes when the next action on the row is taken.
  const remind = useSingleFlightMutation({
    mutationFn: () => postJson<ClaimView>(`/api/sheets/${encodeURIComponent(sheetId)}/claims/${c.id}/remind`, { user }),
    onSettled: () => queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
  });
  // An amount (more than 0.00, less than the claim's) is split off an OPEN claim into a new OPEN claim;
  // any other split is refused by the server and shown as the row's error.
  const [splitAmount, setSplitAmount] = useState('');
  const split = useSingleFlightMutation({
    mutationFn: (amount: string) => {
      if (!AMOUNT.test(amount)) return Promise.reject(new Error('invalid amount'));
      return postJson<ClaimView>(`/api/sheets/${encodeURIComponent(sheetId)}/claims/${c.id}/split`, { amount, user });
    },
    onSuccess: () => setSplitAmount(''),
    onSettled: () => queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
  });
  // An amount is split off an OPEN claim and the new claim settled at once (PENDING above the clerk
  // limit); a split or a settle that would be refused refuses the whole action, shown as the row's error.
  const [settlePartAmount, setSettlePartAmount] = useState('');
  const settlePart = useSingleFlightMutation({
    mutationFn: (amount: string) => {
      if (!AMOUNT.test(amount)) return Promise.reject(new Error('invalid amount'));
      return postJson<ClaimView>(`/api/sheets/${encodeURIComponent(sheetId)}/claims/${c.id}/settle-part`, { amount, user });
    },
    onSuccess: () => setSettlePartAmount(''),
    onSettled: () => queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
  });
  // A steward re-dates an OPEN or PENDING claim; any other re-date is refused by the server and shown
  // as the row's error, which goes when the date is changed or the next action is taken.
  const [redateTo, setRedateTo] = useState('');
  const redate = useSingleFlightMutation({
    mutationFn: (date: string) => {
      if (date === '') return Promise.reject(new Error('no date'));
      return postJson<ClaimView>(`/api/sheets/${encodeURIComponent(sheetId)}/claims/${c.id}/redate`, { date, user });
    },
    onSuccess: () => setRedateTo(''),
    onSettled: () => queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
  });
  // A steward sets a DRAFT, OPEN or PENDING claim's due-by directly; any other is refused by the server
  // and shown as the row's error, which goes when the date is changed or the next action is taken.
  const [dueByTo, setDueByTo] = useState('');
  const setDue = useSingleFlightMutation({
    mutationFn: (date: string) => {
      if (date === '') return Promise.reject(new Error('no date'));
      return postJson<ClaimView>(`/api/sheets/${encodeURIComponent(sheetId)}/claims/${c.id}/due-by`, { date, user });
    },
    onSuccess: () => setDueByTo(''),
    onSettled: () => queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
  });
  // A draft's amount is changed in the row itself: the same save as the claim editor's (its date, note
  // and correction kept), under the same rules; a refusal is shown as the row's error.
  const [inlineAmount, setInlineAmount] = useState('');
  const inline = useSingleFlightMutation({
    mutationFn: (amount: string) => {
      if (!AMOUNT.test(amount)) return Promise.reject(new Error('invalid amount'));
      return putJson<ClaimView>(`/api/sheets/${encodeURIComponent(sheetId)}/claims/${c.id}`,
        { amount, date: c.date, note: c.note, corrects: c.corrects, ref: c.ref ?? null, tags: c.tags ?? null, user });
    },
    onSuccess: () => setInlineAmount(''),
    onSettled: () => queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
  });
  // A comment (in any status) is kept with its writer and the sheet's today; an empty one, or one the
  // server refuses (a viewer, an archived sheet, the as-of view), is shown as the row's error.
  const [commentText, setCommentText] = useState('');
  const comment = useSingleFlightMutation({
    mutationFn: (text: string) => {
      if (text === '') return Promise.reject(new Error('empty comment'));
      return postJson<ClaimView>(`/api/sheets/${encodeURIComponent(sheetId)}/claims/${c.id}/comments`, { text, user });
    },
    onSuccess: () => setCommentText(''),
    onSettled: () => queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
  });
  // The claim is shared with another person on the sheet (picked by name): they hold a percent (two
  // decimals, more than 0.00) of its due. The server refuses the claim's own person, a person already
  // holding a share, shares totalling more than 100.00, and a SETTLED, VOID or DELETED claim: the row's error.
  const [shareWith, setShareWith] = useState('');
  const [sharePct, setSharePct] = useState('');
  const share = useSingleFlightMutation({
    mutationFn: (s: { personId: string; share: string }) => {
      if (s.personId === '') return Promise.reject(new Error('no person'));
      if (!/^\d{1,3}(\.\d{1,2})?$/.test(s.share)) return Promise.reject(new Error('invalid share'));
      return postJson<ClaimView>(`/api/sheets/${encodeURIComponent(sheetId)}/claims/${c.id}/shares`,
        { personId: Number(s.personId), share: s.share, user });
    },
    onSuccess: () => {
      setShareWith('');
      setSharePct('');
    },
    onSettled: () => queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
  });
  // A line (label, quantity of at least 1, unit amount of two decimals) is added to a DRAFT claim, whose
  // amount becomes its lines' total; it counts as editing the claim, so the server refuses it for a claim
  // that is not a DRAFT, in a closed period or locked by another user's editor, shown as the row's error.
  const [lineLabel, setLineLabel] = useState('');
  const [lineQty, setLineQty] = useState('');
  const [lineUnit, setLineUnit] = useState('');
  const line = useSingleFlightMutation({
    mutationFn: (l: { label: string; qty: string; unit: string }) => {
      if (l.label === '') return Promise.reject(new Error('no label'));
      if (!/^0*[1-9]\d{0,5}$/.test(l.qty)) return Promise.reject(new Error('invalid qty'));
      if (!/^\d{1,9}(\.\d{1,2})?$/.test(l.unit)) return Promise.reject(new Error('invalid unit'));
      return postJson<ClaimView>(`/api/sheets/${encodeURIComponent(sheetId)}/claims/${c.id}/lines`, { ...l, user });
    },
    onSuccess: () => {
      setLineLabel('');
      setLineQty('');
      setLineUnit('');
    },
    onSettled: () => queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
  });
  // Only a draft can be edited; pressing Edit on any other claim is refused with the row's error.
  // A refusal the screen can tell at once (false: none) is shown as the row's error, as is one the server gives.
  const [editRefused, setEditRefused] = useState<string | false>(false);
  const roles = useRoles(sheetId);
  const delegations = useDelegations(sheetId);
  const editingNow = useRef(editing);
  editingNow.current = editing;
  // The edit button locks a claim that can be edited for every other user until its editor is saved
  // or cancelled (or the sheet's today changes); the server refuses one that cannot be edited (in a
  // closed period, or locked by another user's editor) or a viewer's press, shown as the row's error.
  const lock = useSingleFlightMutation({
    mutationFn: () => postJson<ClaimView>(`/api/sheets/${encodeURIComponent(sheetId)}/claims/${c.id}/lock`, { user }),
    onError: () => onLockRefused(),
    // Cancelled while the lock was being taken: it is released again.
    onSuccess: () => {
      if (!editingNow.current) {
        return postJson<ClaimView>(`/api/sheets/${encodeURIComponent(sheetId)}/claims/${c.id}/unlock`, { user })
          .then(() => undefined, () => undefined);
      }
    },
    onSettled: () => queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
  });
  const act = (action: StatusAction) => {
    setEditRefused(false);
    lock.reset();
    move.reset();
    defer.reset();
    waive.reset();
    assign.reset();
    hold.reset();
    proof.reset();
    remind.reset();
    split.reset();
    settlePart.reset();
    redate.reset();
    setDue.reset();
    inline.reset();
    comment.reset();
    share.reset();
    line.reset();
    status.reset();
    status.mutate(action);
  };
  const reassign = () => {
    setEditRefused(false);
    lock.reset();
    status.reset();
    defer.reset();
    waive.reset();
    assign.reset();
    hold.reset();
    proof.reset();
    remind.reset();
    split.reset();
    settlePart.reset();
    redate.reset();
    setDue.reset();
    inline.reset();
    comment.reset();
    share.reset();
    line.reset();
    move.reset();
    move.mutate(moveTo);
  };
  const deferClaim = () => {
    setEditRefused(false);
    lock.reset();
    status.reset();
    move.reset();
    proof.reset();
    remind.reset();
    split.reset();
    settlePart.reset();
    redate.reset();
    setDue.reset();
    inline.reset();
    comment.reset();
    share.reset();
    line.reset();
    defer.reset();
    waive.reset();
    assign.reset();
    hold.reset();
    defer.mutate(deferTo.trim());
  };
  const waiveClaim = () => {
    setEditRefused(false);
    lock.reset();
    status.reset();
    move.reset();
    defer.reset();
    proof.reset();
    remind.reset();
    split.reset();
    settlePart.reset();
    redate.reset();
    setDue.reset();
    inline.reset();
    comment.reset();
    share.reset();
    line.reset();
    waive.reset();
    assign.reset();
    hold.reset();
    waive.mutate();
  };
  const assignReview = () => {
    setEditRefused(false);
    lock.reset();
    status.reset();
    move.reset();
    defer.reset();
    waive.reset();
    hold.reset();
    proof.reset();
    remind.reset();
    split.reset();
    settlePart.reset();
    redate.reset();
    setDue.reset();
    inline.reset();
    comment.reset();
    share.reset();
    line.reset();
    assign.reset();
    assign.mutate(assignTo);
  };
  const holdClaim = () => {
    setEditRefused(false);
    lock.reset();
    status.reset();
    move.reset();
    defer.reset();
    waive.reset();
    assign.reset();
    proof.reset();
    remind.reset();
    split.reset();
    settlePart.reset();
    redate.reset();
    setDue.reset();
    inline.reset();
    comment.reset();
    share.reset();
    line.reset();
    hold.reset();
    hold.mutate();
  };
  const addProof = () => {
    setEditRefused(false);
    lock.reset();
    status.reset();
    move.reset();
    defer.reset();
    waive.reset();
    assign.reset();
    hold.reset();
    split.reset();
    settlePart.reset();
    redate.reset();
    setDue.reset();
    inline.reset();
    comment.reset();
    share.reset();
    line.reset();
    proof.reset();
    remind.reset();
    proof.mutate(proofKind);
  };
  const remindClaim = () => {
    setEditRefused(false);
    lock.reset();
    status.reset();
    move.reset();
    defer.reset();
    waive.reset();
    assign.reset();
    hold.reset();
    proof.reset();
    split.reset();
    settlePart.reset();
    redate.reset();
    setDue.reset();
    inline.reset();
    comment.reset();
    share.reset();
    line.reset();
    remind.reset();
    remind.mutate();
  };
  const splitClaim = () => {
    setEditRefused(false);
    lock.reset();
    status.reset();
    move.reset();
    defer.reset();
    waive.reset();
    assign.reset();
    hold.reset();
    proof.reset();
    remind.reset();
    split.reset();
    settlePart.reset();
    redate.reset();
    setDue.reset();
    inline.reset();
    comment.reset();
    share.reset();
    line.reset();
    split.mutate(splitAmount.trim());
  };

  const settlePartClaim = () => {
    setEditRefused(false);
    lock.reset();
    status.reset();
    move.reset();
    defer.reset();
    waive.reset();
    assign.reset();
    hold.reset();
    proof.reset();
    remind.reset();
    split.reset();
    settlePart.reset();
    redate.reset();
    setDue.reset();
    inline.reset();
    comment.reset();
    share.reset();
    line.reset();
    settlePart.mutate(settlePartAmount.trim());
  };

  const redateClaim = () => {
    setEditRefused(false);
    lock.reset();
    status.reset();
    move.reset();
    defer.reset();
    waive.reset();
    assign.reset();
    hold.reset();
    proof.reset();
    remind.reset();
    split.reset();
    settlePart.reset();
    redate.reset();
    setDue.reset();
    inline.reset();
    comment.reset();
    share.reset();
    line.reset();
    redate.mutate(redateTo.trim());
  };

  const setDueByClaim = () => {
    setEditRefused(false);
    lock.reset();
    status.reset();
    move.reset();
    defer.reset();
    waive.reset();
    assign.reset();
    hold.reset();
    proof.reset();
    remind.reset();
    split.reset();
    settlePart.reset();
    redate.reset();
    setDue.reset();
    inline.reset();
    comment.reset();
    share.reset();
    line.reset();
    setDue.mutate(dueByTo.trim());
  };

  const saveInline = () => {
    setEditRefused(false);
    lock.reset();
    status.reset();
    move.reset();
    defer.reset();
    waive.reset();
    assign.reset();
    hold.reset();
    proof.reset();
    remind.reset();
    split.reset();
    settlePart.reset();
    redate.reset();
    setDue.reset();
    inline.reset();
    comment.reset();
    share.reset();
    line.reset();
    inline.mutate(inlineAmount.trim());
  };

  const addComment = () => {
    setEditRefused(false);
    lock.reset();
    status.reset();
    move.reset();
    defer.reset();
    waive.reset();
    assign.reset();
    hold.reset();
    proof.reset();
    remind.reset();
    split.reset();
    settlePart.reset();
    redate.reset();
    setDue.reset();
    inline.reset();
    comment.reset();
    share.reset();
    line.reset();
    comment.mutate(commentText.trim());
  };

  const addShare = () => {
    setEditRefused(false);
    lock.reset();
    status.reset();
    move.reset();
    defer.reset();
    waive.reset();
    assign.reset();
    hold.reset();
    proof.reset();
    remind.reset();
    split.reset();
    settlePart.reset();
    redate.reset();
    setDue.reset();
    inline.reset();
    comment.reset();
    line.reset();
    share.reset();
    share.mutate({ personId: shareWith, share: sharePct.trim() });
  };

  const addLine = () => {
    setEditRefused(false);
    lock.reset();
    status.reset();
    move.reset();
    defer.reset();
    waive.reset();
    assign.reset();
    hold.reset();
    proof.reset();
    remind.reset();
    split.reset();
    settlePart.reset();
    redate.reset();
    setDue.reset();
    inline.reset();
    comment.reset();
    share.reset();
    line.reset();
    line.mutate({ label: lineLabel.trim(), qty: lineQty.trim(), unit: lineUnit.trim() });
  };

  return (
    <li data-testid={`claim-row-${c.id}`}>
      <input
        type="checkbox"
        data-testid="claim-select"
        aria-label="Select claim"
        checked={selection.selected.has(c.id)}
        onChange={(e) => selection.toggle(c.id, e.target.checked)}
      />{' '}
      <span data-testid="claim-number">{c.number ?? ''}</span>{' '}
      <span data-testid="claim-amount">{c.amount}</span>{' '}
      <span data-testid="claim-corrects">{c.corrects ?? ''}</span>{' '}
      <span data-testid="claim-date">{c.date}</span>{' '}
      <span data-testid="claim-note">{c.note}</span>{' '}
      <span data-testid="claim-ref">{c.ref ?? ''}</span>{' '}
      <span data-testid="claim-tags">{c.tags ?? ''}</span>{' '}
      <span data-testid="claim-period">{periodOf(periods.data, c.dueBy)?.name ?? ''}</span>{' '}
      <span data-testid="claim-due">{claimDue(c, rates, grade, settings.data?.floor, late)}</span>{' '}
      <span data-testid="claim-policy">{settings.data ? policyVersionOn(settings.data.policyVersions, c.date) : ''}</span>{' '}
      <span data-testid="claim-stated">{c.stated ? 'yes' : 'no'}</span>{' '}
      <span data-testid="claim-status">{c.status}</span>{' '}
      <span data-testid="claim-review-late">{isReviewLate(c, settings.data?.reviewSla, today) ? 'yes' : 'no'}</span>{' '}
      <span data-testid="claim-pending-late">{isPendingLate(c, settings.data?.pendingSla, today) ? 'yes' : 'no'}</span>{' '}
      <span data-testid="claim-batch">{c.settleBatch ?? ''}</span>{' '}
      <span data-testid="claim-opened-by">{c.openedBy ?? ''}</span>{' '}
      <span data-testid="claim-due-by">{dueBy(c)}</span>{' '}
      <span data-testid="claim-overdue">{isOverdue(c, today, grade, settings.data?.history) ? 'yes' : 'no'}</span>{' '}
      {/* Shown while the deferral date is ahead of the sheet's today, whatever the claim's status since — but not
          while a statement binds the claim: the deferral takes effect only once the binding ends. */}
      <span data-testid="claim-deferred">
        {!isBound(c) && (c.deferred || (!!c.deferredUntil && !!today && today < c.deferredUntil)) ? 'yes' : 'no'}
      </span>{' '}
      <span data-testid="claim-held">{c.held ? 'yes' : 'no'}</span>{' '}
      <span data-testid="claim-waived">{c.waived ? 'yes' : 'no'}</span>{' '}
      Review by <span data-testid="claim-review-assigned">{c.reviewAssigned ?? ''}</span>{' '}
      <span data-testid="claim-deferred-until">{c.deferredUntil ?? ''}</span>{' '}
      <span data-testid="claim-proofs">{c.proofs ?? 0}</span>{' '}
      (receipts <span data-testid="claim-proofs-receipt">{c.proofsReceipt ?? 0}</span>, photos{' '}
      <span data-testid="claim-proofs-photo">{c.proofsPhoto ?? 0}</span>){' '}
      <span data-testid="claim-reminded">{c.remindedOn ?? ''}</span>{' '}
      <span data-testid="claim-split-from">{c.splitFrom ?? ''}</span>{' '}
      <span data-testid="claim-late-entry">{c.lateEntry ? 'yes' : 'no'}</span>{' '}
      {editing ? (
        <button type="button" data-testid="claim-cancel" onClick={onCancel}>
          Cancel
        </button>
      ) : (
        <button
          type="button"
          data-testid="claim-edit"
          onClick={() => {
            status.reset();
            move.reset();
            defer.reset();
            waive.reset();
            assign.reset();
            hold.reset();
            proof.reset();
    remind.reset();
            split.reset();
            settlePart.reset();
            redate.reset();
            setDue.reset();
            inline.reset();
            comment.reset();
            share.reset();
    line.reset();
            lock.reset();
            const me = user.trim();
            const refusal = c.status === 'DELETED'
              ? 'A DELETED claim cannot be edited; restore it first.'
              : c.status !== 'DRAFT'
              ? `A ${c.status} claim cannot be edited; void it and add a new one.`
              : roles.data?.some((r) => r.name === me && r.role === 'viewer')
                  // A delegation in force on the sheet's today makes the user act as a steward.
                  && !delegations.data?.some((d) => d.name === me && d.from <= today && today <= d.to)
                ? 'You may not edit claims on this sheet.'
                : periodOf(periods.data, c.dueBy)?.closed
                  ? 'No claim due inside a closed period can be edited.'
                  : c.lockedBy !== null && c.lockedBy !== me
                    ? `This claim is being edited by ${c.lockedBy}; try again once they have saved or cancelled.`
                    : false;
            setEditRefused(refusal);
            if (refusal !== false) return;
            onEdit(c);
            lock.mutate();
          }}
        >
          Edit
        </button>
      )}{' '}
      <input
        data-testid="claim-inline-amount"
        aria-label="New amount"
        placeholder="Amount"
        inputMode="decimal"
        value={inlineAmount}
        onChange={(e) => {
          setInlineAmount(e.target.value);
          inline.reset();
          comment.reset();
          share.reset();
    line.reset();
        }}
      />{' '}
      <button type="button" data-testid="claim-inline-save" disabled={inline.isPending} onClick={saveInline}>
        Save amount
      </button>{' '}
      <button type="button" data-testid="claim-open" disabled={status.isPending} onClick={() => act('open')}>
        Open
      </button>{' '}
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
      <button type="button" data-testid="claim-settle" disabled={status.isPending} onClick={() => act('settle')}>
        Settle
      </button>{' '}
      {voidReasons.length > 0 && (
        <>
          <select
            data-testid="claim-void-reason"
            aria-label="Reason for voiding"
            value={voidReason}
            onChange={(e) => {
              setVoidReason(e.target.value);
              status.reset();
            }}
          >
            <option value="">Void reason…</option>
            {voidReasons.map((v) => (
              <option key={v.id} value={v.reason}>
                {v.reason}
              </option>
            ))}
          </select>{' '}
        </>
      )}
      <button type="button" data-testid="claim-void" disabled={status.isPending} onClick={() => act('void')}>
        Void
      </button>{' '}
      <button type="button" data-testid="claim-delete" disabled={status.isPending} onClick={() => act('delete')}>
        Delete
      </button>{' '}
      <button type="button" data-testid="claim-restore" disabled={status.isPending} onClick={() => act('restore')}>
        Restore
      </button>{' '}
      <button type="button" data-testid="claim-review" disabled={status.isPending} onClick={() => act('review')}>
        Review
      </button>{' '}
      <button type="button" data-testid="claim-approve" disabled={status.isPending} onClick={() => act('approve')}>
        Approve
      </button>{' '}
      <button type="button" data-testid="claim-resettle" disabled={status.isPending} onClick={() => act('resettle')}>
        Re-settle
      </button>{' '}
      <input
        data-testid="claim-reject-reason"
        aria-label="Reason for rejecting"
        placeholder="Reject reason"
        value={reason}
        onChange={(e) => {
          setReason(e.target.value);
          status.reset();
        }}
      />{' '}
      <button type="button" data-testid="claim-reject" disabled={status.isPending} onClick={() => act('reject')}>
        Reject
      </button>{' '}
      <select
        data-testid="claim-reassign-to"
        aria-label="Move claim to"
        value={moveTo}
        onChange={(e) => {
          setMoveTo(e.target.value);
          move.reset();
        }}
      >
        <option value="">Move to…</option>
        {others.map((p) => (
          <option key={p.id} value={String(p.id)}>
            {p.name}
          </option>
        ))}
      </select>{' '}
      <button type="button" data-testid="claim-reassign" disabled={move.isPending} onClick={reassign}>
        Move
      </button>
      <input
        type="date"
        data-testid="claim-defer-date"
        aria-label="Defer until"
        value={deferTo}
        onChange={(e) => {
          setDeferTo(e.target.value);
          defer.reset();
          waive.reset();
          assign.reset();
          hold.reset();
        }}
      />{' '}
      <button type="button" data-testid="claim-defer" disabled={defer.isPending} onClick={deferClaim}>
        Defer
      </button>{' '}
      <button type="button" data-testid="claim-waive" disabled={waive.isPending} onClick={waiveClaim}>
        Waive late charge
      </button>{' '}
      <input
        data-testid="claim-review-user"
        aria-label="Assign review to"
        value={assignTo}
        onChange={(e) => {
          setAssignTo(e.target.value);
          assign.reset();
        }}
      />{' '}
      <button type="button" data-testid="claim-review-assign" disabled={assign.isPending} onClick={assignReview}>
        Assign review
      </button>{' '}
      <button type="button" data-testid="claim-hold" disabled={hold.isPending} onClick={holdClaim}>
        {c.held ? 'Release' : 'Hold'}
      </button>{' '}
      <select
        data-testid="claim-proof-kind"
        aria-label="Proof kind"
        value={proofKind}
        onChange={(e) => {
          proof.reset();
          setProofKind(e.target.value);
        }}
      >
        <option value="">(receipt)</option>
        <option value="receipt">receipt</option>
        <option value="photo">photo</option>
      </select>{' '}
      <button type="button" data-testid="claim-proof" disabled={proof.isPending} onClick={addProof}>
        Add proof
      </button>{' '}
      <button type="button" data-testid="claim-remind" disabled={remind.isPending} onClick={remindClaim}>
        Remind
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
          settlePart.reset();
    redate.reset();
    setDue.reset();
    inline.reset();
    comment.reset();
    share.reset();
    line.reset();
        }}
      />{' '}
      <button type="button" data-testid="claim-split" disabled={split.isPending} onClick={splitClaim}>
        Split
      </button>{' '}
      <input
        data-testid="claim-settle-part-amount"
        aria-label="Amount to settle"
        placeholder="Settle amount"
        inputMode="decimal"
        value={settlePartAmount}
        onChange={(e) => {
          setSettlePartAmount(e.target.value);
          settlePart.reset();
        }}
      />{' '}
      <button type="button" data-testid="claim-settle-part" disabled={settlePart.isPending} onClick={settlePartClaim}>
        Settle part
      </button>{' '}
      <input
        type="date"
        data-testid="claim-date-new"
        aria-label="New date"
        value={redateTo}
        onChange={(e) => {
          setRedateTo(e.target.value);
          redate.reset();
          setDue.reset();
          inline.reset();
          comment.reset();
          share.reset();
    line.reset();
        }}
      />{' '}
      <button type="button" data-testid="claim-redate" disabled={redate.isPending} onClick={redateClaim}>
        Re-date
      </button>{' '}
      <input
        type="date"
        data-testid="claim-due-by-new"
        aria-label="New due-by"
        value={dueByTo}
        onChange={(e) => {
          setDueByTo(e.target.value);
          setDue.reset();
        }}
      />{' '}
      <button type="button" data-testid="claim-set-due-by" disabled={setDue.isPending} onClick={setDueByClaim}>
        Set due-by
      </button>
      {' '}<ClaimTimeline sheetId={sheetId} claimId={c.id} />
      <ol data-testid="claim-log">
        {(c.log ?? []).map((e, i) => (
          <li key={i} data-testid="claim-log-line">
            {logLine(e)}
          </li>
        ))}
      </ol>
      <ol data-testid="claim-comments">
        {(c.comments ?? []).map((m, i) => (
          <li key={i} data-testid="claim-comments-line">
            {commentLine(m)}
          </li>
        ))}
      </ol>
      <input
        data-testid="claim-comment-text"
        aria-label="Comment"
        placeholder="Comment"
        value={commentText}
        onChange={(e) => {
          setCommentText(e.target.value);
          comment.reset();
          share.reset();
    line.reset();
        }}
      />{' '}
      <button type="button" data-testid="claim-comment-add" disabled={comment.isPending} onClick={addComment}>
        Comment
      </button>
      <span data-testid="claim-shares">{sharesLine(c, people.data ?? [])}</span>{' '}
      <select
        data-testid="claim-share-select"
        aria-label="Share with"
        value={shareWith}
        onChange={(e) => {
          setShareWith(e.target.value);
          share.reset();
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
          share.reset();
        }}
      />{' '}
      <button type="button" data-testid="claim-share-add" disabled={share.isPending} onClick={addShare}>
        Share
      </button>
      <ol data-testid="claim-lines">
        {(c.lines ?? []).map((l, i) => (
          <li key={i} data-testid="claim-lines-line">
            {lineLine(l)}
          </li>
        ))}
      </ol>
      <input
        data-testid="claim-line-label"
        aria-label="Line label"
        placeholder="Line label"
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
        placeholder="Unit amount"
        inputMode="decimal"
        value={lineUnit}
        onChange={(e) => {
          setLineUnit(e.target.value);
          line.reset();
        }}
      />{' '}
      <button type="button" data-testid="claim-line-add" disabled={line.isPending} onClick={addLine}>
        Add line
      </button>
      {line.isError && (
        <p role="alert" data-testid="claim-error">
          {!(line.error instanceof HttpError)
            ? line.error.message === 'no label'
              ? 'A line needs a label.'
              : line.error.message === 'invalid qty'
              ? 'A line\'s quantity is a whole number, at least 1.'
              : 'A line\'s unit amount has at most two decimals.'
            : line.error.status === 403
            ? 'You may not change anything on this sheet.'
            : line.error.status === 423
            ? `This claim is being edited by ${c.lockedBy ?? 'another user'}; try again once they have saved or cancelled.`
            : line.error.status === 409 && c.status !== 'DRAFT'
            ? `A ${c.status} claim cannot be edited, so it cannot take a line.`
            : line.error.status === 409
            ? 'No claim due inside a closed period can take a line.'
            : 'The line could not be added.'}
        </p>
      )}
      {share.isError && (
        <p role="alert" data-testid="claim-error">
          {!(share.error instanceof HttpError)
            ? share.error.message === 'no person'
              ? 'Pick the person to share the claim with.'
              : 'A share is a percent with at most two decimals, more than 0.00.'
            : share.error.status === 400
            ? 'A share is a percent with at most two decimals, more than 0.00.'
            : share.error.status === 403
            ? 'You may not change anything on this sheet.'
            : ['SETTLED', 'VOID', 'DELETED'].includes(c.status)
            ? `A ${c.status} claim cannot be shared.`
            : share.error.status === 409
            ? 'The claim cannot be shared with its own person or a person already holding a share, and its shares cannot total more than 100.00.'
            : 'The claim could not be shared.'}
        </p>
      )}
      {comment.isError && (
        <p role="alert" data-testid="claim-error">
          {!(comment.error instanceof HttpError) || comment.error.status === 400
            ? 'A comment cannot be empty.'
            : comment.error.status === 403
            ? 'You may not change anything on this sheet.'
            : comment.error.status === 409
            ? 'Nothing can be changed while the sheet is shown as of a date.'
            : 'The comment could not be added.'}
        </p>
      )}
      {move.isError && (
        <p role="alert" data-testid="claim-error">
          {!(move.error instanceof HttpError)
            ? 'Pick the person to move the claim to.'
            : move.error.status === 403
            ? 'Your role may not move a claim to another person on this sheet.'
            : c.status === 'SETTLED' || c.status === 'VOID'
            ? `A ${c.status} claim cannot be moved.`
            : periodOf(periods.data, c.dueBy)?.closed
            ? `No claim due inside the closed period ${periodOf(periods.data, c.dueBy)?.name} can change.`
            : c.amount.startsWith('-')
            ? 'A correction stays with the person whose claim it corrects.'
            : 'The claim cannot be moved to that person (retired before its date).'}
        </p>
      )}
      {hold.isError && (
        <p role="alert" data-testid="claim-error">
          {c.status !== 'OPEN' && c.status !== 'PENDING'
            ? `Only an OPEN or PENDING claim can be held or released; this one is ${c.status}.`
            : 'The claim could not be held or released.'}
        </p>
      )}
      {assign.isError && (
        <p role="alert" data-testid="claim-error">
          {assign.error instanceof HttpError && assign.error.status === 403
            ? 'Only a steward can assign a review.'
            : c.status !== 'REVIEW'
            ? `Only a REVIEW claim's review can be assigned; this one is ${c.status}.`
            : 'Name the user to assign the review to.'}
        </p>
      )}
      {waive.isError && (
        <p role="alert" data-testid="claim-error">
          {waive.error instanceof HttpError && waive.error.status === 403
            ? 'Only a steward can waive a late charge.'
            : c.waived
            ? 'This claim\'s late charge is already waived.'
            : c.status !== 'OPEN' && c.status !== 'PENDING'
            ? `Only an OPEN or PENDING claim's late charge can be waived; this one is ${c.status}.`
            : 'The late charge could not be waived.'}
        </p>
      )}
      {defer.isError && (
        <p role="alert" data-testid="claim-error">
          {!(defer.error instanceof HttpError)
            ? 'Pick the date to defer the claim until.'
            : c.status !== 'OPEN'
            ? `Only an OPEN claim can be deferred; this one is ${c.status}.`
            : periodOf(periods.data, c.dueBy)?.closed
            ? `No claim due inside the closed period ${periodOf(periods.data, c.dueBy)?.name} can change.`
            : `A claim is deferred to a date after today (${today}).`}
        </p>
      )}
      {proof.isError && (
        <p role="alert" data-testid="claim-error">
          {periodOf(periods.data, c.dueBy)?.closed
            ? `No claim due inside the closed period ${periodOf(periods.data, c.dueBy)?.name} can change.`
            : `A ${c.status} claim cannot take a proof.`}
        </p>
      )}
      {remind.isError && (
        <p role="alert" data-testid="claim-error">
          {remind.error instanceof HttpError && remind.error.status === 403
            ? 'Your role may not remind a claim on this sheet.'
            : c.status !== 'OPEN' && c.status !== 'PENDING'
            ? `Only an OPEN or PENDING claim can be reminded; this one is ${c.status}.`
            : `The claim was already reminded today (${today}).`}
        </p>
      )}
      {split.isError && (
        <p role="alert" data-testid="claim-error">
          {!(split.error instanceof HttpError)
            ? 'The amount to split off is a number with at most two decimals.'
            : split.error.status === 403
            ? 'Your role may not open a claim on this sheet, so it may not split one.'
            : periodOf(periods.data, c.dueBy)?.closed
            ? `No claim due inside the closed period ${periodOf(periods.data, c.dueBy)?.name} can change.`
            : c.status !== 'OPEN' || c.deferred
            ? `Only an OPEN claim can be split; this one is ${c.status === 'OPEN' ? 'deferred' : c.status}.`
            : `The amount split off must be more than 0.00 and less than ${c.amount}.`}
        </p>
      )}
      {settlePart.isError && (
        <p role="alert" data-testid="claim-error">
          {!(settlePart.error instanceof HttpError)
            ? 'The amount to settle is a number with at most two decimals.'
            : settlePart.error.status === 403
            ? 'Your role may not open and settle a claim on this sheet, so it may not part-settle one.'
            : periodOf(periods.data, c.dueBy)?.closed
            ? `No claim due inside the closed period ${periodOf(periods.data, c.dueBy)?.name} can change.`
            : c.status !== 'OPEN' || c.deferred
            ? `Only an OPEN claim can be part-settled; this one is ${c.status === 'OPEN' ? 'deferred' : c.status}.`
            : settlePart.error.status === 428
            ? 'This claim needs a proof before any part of it can be settled.'
            : user.trim() === c.openedBy || user.trim() === c.editedBy
            ? 'The user who opened or last edited a claim cannot settle any part of it.'
            : `The amount settled must be more than 0.00 and less than ${c.amount}.`}
        </p>
      )}
      {setDue.isError && (
        <p role="alert" data-testid="claim-error">
          {!(setDue.error instanceof HttpError)
            ? 'Pick the new due-by for the claim.'
            : setDue.error.status === 403
            ? "Only a steward can set a claim's due-by."
            : c.status !== 'DRAFT' && c.status !== 'OPEN' && c.status !== 'PENDING'
            ? `Only a DRAFT, OPEN or PENDING claim's due-by can be set; this one is ${c.status}.`
            : 'No claim due inside a closed period can change.'}
        </p>
      )}
      {redate.isError && (
        <p role="alert" data-testid="claim-error">
          {!(redate.error instanceof HttpError)
            ? 'Pick the new date for the claim.'
            : redate.error.status === 403
            ? 'Only a steward can re-date a claim.'
            : c.status !== 'OPEN' && c.status !== 'PENDING'
            ? `Only an OPEN or PENDING claim can be re-dated; this one is ${c.status}.`
            : periodOf(periods.data, c.dueBy)?.closed
            ? `No claim due inside the closed period ${periodOf(periods.data, c.dueBy)?.name} can change.`
            : 'A claim cannot be dated after its person retired.'}
        </p>
      )}
      {lock.isError && (
        <p role="alert" data-testid="claim-error">
          {lock.error instanceof HttpError && lock.error.status === 423
            ? 'This claim is being edited by another user; try again once they have saved or cancelled.'
            : lock.error instanceof HttpError && lock.error.status === 403
              ? 'You may not edit claims on this sheet.'
              : lock.error instanceof HttpError && lock.error.status === 409 && periodOf(periods.data, c.dueBy)?.closed
                ? 'No claim due inside a closed period can be edited.'
                : `This ${c.status} claim cannot be edited.`}
        </p>
      )}
      {inline.isError && (
        <p role="alert" data-testid="claim-error">
          {!(inline.error instanceof HttpError)
            ? 'A claim needs an amount with at most two decimals; a negative one is a correction.'
            : inline.error.status === 403
            ? 'You may not edit claims on this sheet.'
            : inline.error.status === 423
            ? 'This claim is being edited by another user; try again once they have saved or cancelled.'
            : inline.error.status === 422
            ? 'A claim with lines has their total as its amount; add a line to change it.'
            : c.status !== 'DRAFT'
            ? `A ${c.status} claim cannot be edited; void it and add a new one.`
            : periodOf(periods.data, c.dueBy)?.closed
            ? 'No claim due inside a closed period can be edited.'
            : inline.variables?.startsWith('-')
            ? 'A negative amount is a correction: it is entered with the number of the settled claim it corrects.'
            : 'This claim cannot be edited.'}
        </p>
      )}
      {editRefused !== false && (
        <p role="alert" data-testid="claim-error">
          {editRefused}
        </p>
      )}
      {status.isError && (
        <p role="alert" data-testid="claim-error">
          {status.variables === 'reject' && c.status === 'PENDING' && !(status.error instanceof HttpError)
            ? 'A rejection needs a reason.'
            : status.variables === 'void' && (!(status.error instanceof HttpError) || status.error.status === 400)
            ? 'A void needs a reason chosen from the sheet\'s list.'
            : (status.variables === 'approve' || status.variables === 'reject') && c.status === 'PENDING'
                && status.error instanceof HttpError && status.error.status === 403
            ? `Only a steward or the person's approver can ${status.variables} a pending claim.`
            : status.variables === 'review' && c.status === 'REVIEW'
                && status.error instanceof HttpError && status.error.status === 403
            ? 'Only a steward can review a claim.'
            : status.variables === 'resettle' && c.status === 'SETTLED'
                && status.error instanceof HttpError && status.error.status === 403
            ? 'Only a steward can re-settle a claim.'
            : status.variables === 'void' && c.status === 'SETTLED'
                && status.error instanceof HttpError && status.error.status === 403
            ? 'Only a steward can void a settled claim.'
            : status.variables === 'void' && c.status === 'SETTLED' && !periodOf(periods.data, c.dueBy)?.closed
            ? 'A settled claim can be voided only within 7 days of its settlement.'
            : status.variables === 'approve' && c.status === 'PENDING' && c.openedBy === user
            ? 'The user who opened a claim cannot approve it.'
            : status.variables === 'approve' && c.status === 'PENDING' && c.editedBy === user
            ? 'The user who last edited a claim cannot approve it.'
            : status.variables === 'open' && status.error instanceof HttpError && status.error.status === 422
            ? 'A claim whose due is above the note threshold cannot be opened without a note.'
            : status.error instanceof HttpError && status.error.status === 428
            ? settings.data?.proofKinds
              ? `A claim whose due is above the proof threshold cannot be ${DONE[status.variables ?? 'settle']} without a proof of each kind: ${settings.data.proofKinds}.`
              : `A claim whose due is above the proof threshold cannot be ${DONE[status.variables ?? 'settle']} without a proof.`
            : status.error instanceof HttpError && status.error.status === 403
            ? `Your role may not ${status.variables ?? 'change'} a claim on this sheet.`
            : periodOf(periods.data, c.dueBy)?.closed
            ? `No claim due inside the closed period ${periodOf(periods.data, c.dueBy)?.name} can change.`
            : status.variables === 'delete' && c.status !== 'DRAFT'
            ? `Only a DRAFT claim can be deleted; this one is ${c.status}.`
            : status.variables === 'restore' && c.status === 'DELETED'
            ? 'A deleted claim can be restored only on the day it was deleted.'
            : status.variables === 'restore'
            ? `Only a DELETED claim can be restored; this one is ${c.status}.`
            : status.variables === 'settle' && c.status === 'OPEN' && c.openedBy === user
            ? 'The user who opened a claim cannot settle it.'
            : status.variables === 'settle' && c.status === 'OPEN' && c.editedBy === user
            ? 'The user who last edited a claim cannot settle it.'
            : status.variables === 'settle' && c.status === 'OPEN' && c.deferred
            ? `A claim deferred until ${c.deferredUntil} cannot be settled.`
            : <>A {c.status} claim cannot be {DONE[status.variables ?? 'open']}.</>}
        </p>
      )}
    </li>
  );
}

export const contributions = [
  PersonHead.fill({ order: 10, Component: ClaimsHead }),
  PersonCells.fill({ order: 10, Component: PersonClaims }),
];
