import { useQuery } from '@tanstack/react-query';
import { deleteJson, getJson, postJson, putJson } from '../../api/http';
import { sheetKey } from '../sheet/sheetQuery';

/** Where a claim is in its life: DRAFT -> OPEN -> SETTLED; a DRAFT, OPEN or PENDING claim can become VOID.
 *  A clerk settling above the clerk limit makes it PENDING: a steward approves it (SETTLED) or rejects it (OPEN).
 *  A claim whose due is above the review threshold on its date goes to REVIEW when opened: a steward's review makes it OPEN.
 *  A DRAFT claim can be DELETED (it counts nowhere), and restored to DRAFT on the same sheet-today. */
export type ClaimStatus = 'DRAFT' | 'OPEN' | 'PENDING' | 'SETTLED' | 'VOID' | 'DELETED' | 'REVIEW';
/** A status change a claim's buttons ask for. */
export type ClaimAction = 'open' | 'settle' | 'approve' | 'reject' | 'review' | 'void' | 'resettle' | 'delete' | 'restore';

/** Whether a claim is open (OPEN or PENDING): it goes overdue, bears the late charge, and a hold takes it out of the totals. */
export function isOpen(claim: Claim): boolean {
  return claim.status === 'OPEN' || claim.status === 'PENDING';
}

/** Whether a claim's deferral is in effect as of the sheet's today: in a counting status, not bound
 *  by a statement, with a deferred-until date today has not reached. A deferred claim counts in no
 *  total, is not overdue and cannot be settled; a claim deferred while bound stays in the totals until
 *  the binding ends. */
export function isDeferred(claim: Claim, today: string): boolean {
  return counts(claim) && deferralShown(claim, today);
}

/** Whether the claim's row shows it as deferred: it was deferred to a date today has not reached,
 *  whatever status it has moved on to since (a deferred claim voided still shows its deferral), unless a
 *  statement binds it (the deferral takes effect only once the binding ends). */
export function deferralShown(claim: Claim, today: string): boolean {
  return !claim.stated && !!claim.deferredUntil && today !== '' && today < claim.deferredUntil;
}

/** Whether a claim is held to its person's latest statement's figure: stated (a PENDING claim too). */
export function isBound(claim: Claim): boolean {
  return claim.stated;
}

/** A claim as the store holds it; `number` is its number (sheet-wide digits, or <period>-<n> / X-<n> under period numbering), null while DRAFT. `amount` always has two decimals; `date` is yyyy-MM-dd. `settledDue` is the due fixed when it was settled (two decimals), null when none was fixed. `openedBy` is who opened it, null until opened. `stated` is whether the person's latest statement bound it, to the figure `statedDue` (null when n/a). */
export type Claim = {
  id: number;
  /** Where it stands in the order claims were added (the id it was first added under); a
   *  forward-only rate prices only claims added after it was saved. */
  seq?: number | null;
  personId: number;
  amount: string;
  date: string;
  /** The date it is due by (yyyy-MM-dd), fixed when it was created from its grade's terms then. */
  dueBy: string;
  note: string;
  status: ClaimStatus;
  number: string | null;
  settledDue: string | null;
  openedBy: string | null;
  stated: boolean;
  /** Whether a steward waived its late charge: it bears none from then on. */
  waived?: boolean;
  /** Whether the claim is held: it still counts in every total. */
  held?: boolean;
  statedDue: string | null;
  /** The number of the SETTLED claim (same person) this one corrects; null unless it is a correction. */
  corrects: string | null;
  /** The date it is deferred until (yyyy-MM-dd); null when it was never deferred. See {@link isDeferred}. */
  deferredUntil: string | null;
  /** How many proofs the claim has (raised by one at a time). */
  proofs: number;
  /** How many of its proofs are receipts (a proof added with no kind chosen is a receipt). */
  proofReceipts?: number;
  /** How many of its proofs are photos. */
  proofPhotos?: number;
  /** The last sheet-today a reminder was written for it (yyyy-MM-dd); null when never reminded. */
  remindedOn?: string | null;
  /** The number of the bulk settle batch that settled it (or sent it PENDING); null when none did. */
  batch?: number | null;
  /** The number of the claim this one was split off; null unless it was split off another. */
  splitFrom: string | null;
  /** Whether the claim was added while its period was soft-closed. */
  lateEntry?: boolean;
  /** The sheet's today when it last went to REVIEW (yyyy-MM-dd); null when it never has. */
  reviewDay?: string | null;
  /** The sheet's today when it last went to PENDING (yyyy-MM-dd); null when it never has. */
  pendingDay?: string | null;
  /** The claim's external reference, trimmed ('' when it has none); unique on the sheet without regard to case. */
  ref?: string;
  /** The claim's tags as stored: lower-cased, without repeats, sorted and comma separated ('' when it has none). */
  tags?: string;
  /** The reason it was voided with, from the sheet's list; null when none was given. */
  voidReason?: string | null;
  /** Each status the claim has had, oldest first: who moved it there, the sheet's today then (yyyy-MM-dd) and its due then (two decimals, or n/a). */
  log: ClaimLogLine[];
  /** Its comments, oldest first: who wrote each, the sheet's today then (yyyy-MM-dd) and the text. */
  comments?: ClaimComment[];
  /** Its lines, oldest first: a label, a whole quantity and a unit amount (two decimals). A claim with
   *  lines has the amount of its lines. */
  lines?: ClaimLine[];
  /** The people it is shared with, in the order the shares were added: each holds a share (two
   *  decimals) of its due. */
  shares?: ClaimShare[];
  /** The user a steward assigned it to review; null when no one has been. */
  reviewAssignee?: string | null;
};
/** A share of a claim: the person holding it and their share (two decimals, more than 0.00). */
export type ClaimShare = { personId: number; share: string };
/** One line of a claim. */
export type ClaimLine = { label: string; qty: number; unit: string };
/** One comment on a claim. */
export type ClaimComment = { by: string; on: string; text: string };
/** One line of a claim's status log. */
export type ClaimLogLine = { status: ClaimStatus; by: string; on: string; due: string };
/** A claim as the form submits it; a null date takes the sheet's today. A negative amount is a
 *  correction and must name (`corrects`) the number of a SETTLED claim of the same person. */
export type ClaimInput = { amount: string; date: string | null; note: string; corrects: string | null; ref: string | null; tags: string | null };

/** A claim's tags as the screen shows them: sorted, comma and space separated ('' for none). */
export function tagsShown(claim: Claim): string {
  return tagList(claim).join(', ');
}

/** A claim's tags, sorted (empty for none). */
export function tagList(claim: Claim): string[] {
  return (claim.tags ?? '').split(',').filter((t) => t !== '');
}

/** Whether a claim is a correction: its due has no floor and no late charge. */
export function isCorrection(claim: Claim): boolean {
  return claim.corrects !== null && claim.corrects !== undefined;
}

// Kept under the sheet's key, so (re-)loading a sheet drops it and re-reads it from the store.
export const claimsKey = (sheetId: string) => [...sheetKey(sheetId), 'claims'] as const;

const base = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}`;

/** Every claim on the sheet, newest first. */
export function useClaims(sheetId: string, user: string, enabled = true) {
  return useQuery({
    queryKey: claimsKey(sheetId),
    queryFn: () => getJson<Claim[]>(`${base(sheetId)}/claims`, user),
    enabled: enabled && sheetId !== '' && user !== '',
  });
}

export function addClaim(sheetId: string, personId: number, input: ClaimInput, user: string) {
  return postJson<Claim>(`${base(sheetId)}/people/${personId}/claims`, input, user);
}

/** Quick-add a DRAFT claim for the person going by `name`, adding that person (grade A) when new. */
export function quickAdd(sheetId: string, input: { name: string; amount: string }, user: string) {
  return postJson<Claim>(`${base(sheetId)}/quick-add`, input, user);
}

export function updateClaim(sheetId: string, id: number, input: ClaimInput, user: string) {
  return putJson<Claim>(`${base(sheetId)}/claims/${id}`, input, user);
}

/** Change only a DRAFT claim's amount (in its row), by the claim form's rules: refused (403) for a
 *  viewer, (409) for a claim past DRAFT or in a closed period, (423) for one another user is editing,
 *  (422) for a negative amount on a claim that is not a correction. */
export function updateClaimAmount(sheetId: string, id: number, amount: string, user: string) {
  return putJson<Claim>(`${base(sheetId)}/claims/${id}/amount`, { amount }, user);
}

/** Open a claim's editor: the claim is locked for every other user until the editor is saved or
 *  cancelled, or the sheet's today changes. Refused (403) for a viewer, (409) for a claim that cannot
 *  be edited (past DRAFT, or in a closed period), (423) for one another user is editing. */
export function lockClaim(sheetId: string, id: number, user: string) {
  return postJson<Claim>(`${base(sheetId)}/claims/${id}/lock`, {}, user);
}

/** Close a claim's editor without saving: the user's lock on it is released. */
export function unlockClaim(sheetId: string, id: number, user: string) {
  return deleteJson<void>(`${base(sheetId)}/claims/${id}/lock`, user);
}

/** Defer an OPEN claim until a date after the sheet's today; refused (409) for a claim not OPEN or in
 *  a closed period, (422) for a date not after today. */
export function deferClaim(sheetId: string, id: number, until: string, user: string) {
  return postJson<Claim>(`${base(sheetId)}/claims/${id}/defer`, { until }, user);
}

/** Re-date an OPEN or PENDING claim (a steward), returned; refused (403) for anyone but a steward,
 *  (409) for a claim not OPEN or PENDING, a claim in a closed period, a new date inside one, or a new
 *  date after its person's retirement. */
export function redateClaim(sheetId: string, id: number, date: string, user: string) {
  return postJson<Claim>(`${base(sheetId)}/claims/${id}/redate`, { date }, user);
}

/** Split an amount (more than 0.00, less than the claim's amount) off an OPEN claim into a new OPEN
 *  claim, returned; refused (403) for a role that may not open a claim, (409) for a claim not OPEN,
 *  deferred or in a closed period, (422) for an amount out of range. */
export function splitClaim(sheetId: string, id: number, amount: string, user: string) {
  return postJson<Claim>(`${base(sheetId)}/claims/${id}/split`, { amount }, user);
}

/** Part-settle an OPEN claim: split the amount off and settle the new claim at once (PENDING when above
 *  a clerk's limit), returned; a split or settle that would be refused refuses the whole action. */
export function settlePartClaim(sheetId: string, id: number, amount: string, user: string) {
  return postJson<Claim>(`${base(sheetId)}/claims/${id}/settle-part`, { amount }, user);
}

/** Remind an OPEN or PENDING claim; the server refuses (409) any other status, or a second reminder on the same sheet-today. */
/** Hold an OPEN or PENDING claim, or release it when held; refused (409) for any other status. */
export function holdClaim(sheetId: string, id: number, user: string) {
  return postJson<Claim>(`${base(sheetId)}/claims/${id}/hold`, {}, user);
}

/** Set a DRAFT, OPEN or PENDING claim's due-by directly (a steward); it stays as set, a holiday added later does not move it.
 *  Refused (403) for anyone else, (409) for any other status or a due-by inside a closed period. */
export function setClaimDueBy(sheetId: string, id: number, dueBy: string, user: string) {
  return postJson<Claim>(`${base(sheetId)}/claims/${id}/due-by`, { dueBy }, user);
}

/** Waive an OPEN or PENDING claim's late charge (a steward); refused (403) for anyone else, (409) for any other status or a claim already waived. */
export function waiveClaim(sheetId: string, id: number, user: string) {
  return postJson<Claim>(`${base(sheetId)}/claims/${id}/waive`, {}, user);
}

export function remindClaim(sheetId: string, id: number, user: string) {
  return postJson<Claim>(`${base(sheetId)}/claims/${id}/remind`, {}, user);
}

/** Add a line to a DRAFT claim; the server refuses (422) an empty label, a quantity under 1 or a unit
 *  amount with more than two decimals, (409) a claim not DRAFT or in a closed period, (423) one another user is editing. */
export function addClaimLine(sheetId: string, id: number, line: { label: string; qty: number; unit: string }, user: string) {
  return postJson<Claim>(`${base(sheetId)}/claims/${id}/lines`, line, user);
}

/** Comment a claim; the server refuses (422) an empty comment, (403) a viewer, (409) an archived sheet or the as-of view. */
export function commentClaim(sheetId: string, id: number, text: string, user: string) {
  return postJson<Claim>(`${base(sheetId)}/claims/${id}/comments`, { text }, user);
}

/** The kinds a proof may be. */
export const PROOF_KINDS = ['receipt', 'photo'] as const;
export type ProofKind = (typeof PROOF_KINDS)[number];

/** Raise a claim's proofs count by one, a proof of a kind ('': none chosen, a receipt); the server refuses (409) a SETTLED or VOID claim, or one in a closed period. */
export function addProof(sheetId: string, id: number, user: string, kind: ProofKind | '' = '') {
  return postJson<Claim>(`${base(sheetId)}/claims/${id}/proof`, kind === '' ? {} : { kind }, user);
}

/** Move a claim to a new status; the server refuses (409) a change its status does not allow, and (403) a role the permission matrix does not allow to open, settle or void, its opener or last editor settling or approving it, or a clerk approving or rejecting (or re-settling, which a steward does to a SETTLED claim). A reject carries its reason; a void carries the reason chosen from the sheet's list (`voidReason`), which it needs (422) while that list is not empty. */
/** A settle may carry a date (yyyy-MM-dd) to settle as of; blank settles as of the sheet's today. */
export function claimAction(sheetId: string, id: number, action: ClaimAction, user: string, reason?: string, voidReason?: string, settleOn?: string) {
  const body = action === 'reject' ? { reason } : action === 'void' ? { reason: voidReason || null }
    : action === 'settle' && settleOn ? { on: settleOn } : {};
  return postJson<Claim>(`${base(sheetId)}/claims/${id}/${action}`, body, user);
}

/** Move a DRAFT, OPEN or PENDING claim to another person; refused (403) for a role the permission matrix does not allow (by the standing rule, a clerk), (409) for a SETTLED or VOID claim. */
export function shareClaim(sheetId: string, id: number, personId: number, share: string, user: string) {
  return postJson<Claim>(`${base(sheetId)}/claims/${id}/shares`, { personId, share }, user);
}

/** Assign a REVIEW claim to a user to review; refused (403) for anyone but a steward, (400) for a blank user, (409) for a claim not REVIEW. */
export function assignReviewClaim(sheetId: string, id: number, assignee: string, user: string) {
  return postJson<Claim>(`${base(sheetId)}/claims/${id}/review-assignee`, { user: assignee }, user);
}

/** The REVIEW claims assigned to a user to review. */
export function myReviewCount(claims: Claim[], user: string): number {
  return claims.filter((c) => c.status === 'REVIEW' && (c.reviewAssignee ?? '') === user.trim()).length;
}

export function reassignClaim(sheetId: string, id: number, personId: number, user: string) {
  return postJson<Claim>(`${base(sheetId)}/claims/${id}/reassign`, { personId }, user);
}

/** Whether a claim counts toward claimed, due-total and every total: only OPEN, PENDING and SETTLED do. */
export function counts(claim: Claim): boolean {
  return isOpen(claim) || claim.status === 'SETTLED';
}

/** A hold over dates (yyyy-MM-dd), inclusive; a null end is open. */
type HoldSpan = { from: string | null; to: string | null };
/** What takes a person's open claims out of the live totals: their holds, and their retirement date
 *  (yyyy-MM-dd; null: not retired). */
type HoldInfo = { spans: HoldSpan[]; retiredFrom: string | null };
/** Each person's holds and retirement, by person id. */
export type Holds = Map<number, HoldInfo>;

/** The people's holds and retirement, by person id: their open claims dated within a hold, and all
 *  their open claims once the sheet's today reaches their retirement date, count in no live total. */
export function holdsOf(people: { id: number; holds?: HoldSpan[]; retiredFrom?: string | null }[]): Holds {
  return new Map(people.map((p) => [p.id, { spans: p.holds ?? [], retiredFrom: p.retiredFrom ?? null }]));
}

/** Whether a claim counts toward the live totals: it counts, is not deferred as of the sheet's
 *  today, and is not an open (OPEN or PENDING) claim of a person whose retirement date today has
 *  reached, unless a statement binds it. A hold (its person's or its own) takes it out of no total;
 *  a hold only bears on the pools' cuts. */
export function countsLive(claim: Claim, holds: Holds, today: string): boolean {
  if (!counts(claim) || isDeferred(claim, today)) return false;
  if (!isOpen(claim) || isBound(claim)) return true;
  const info = holds.get(claim.personId);
  return !(info && info.retiredFrom !== null && today !== '' && today >= info.retiredFrom);
}

/** Whether a claim counts toward claimed and the claimed-total: as {@link countsLive}. */
export function countsClaimed(claim: Claim, holds: Holds, today: string): boolean {
  return countsLive(claim, holds, today);
}

/** An amount as a claim takes it: 0.00 or more, with up to two decimals. */
export const AMOUNT = /^\d+(\.\d{1,2})?$/;

/** An amount as the claim form takes it: up to two decimals, negative for a correction. */
export const SIGNED_AMOUNT = /^-?\d+(\.\d{1,2})?$/;

/** A two-decimal amount (possibly negative) in whole cents, so sums are exact. */
export function toCents(amount: string): number {
  const negative = amount.startsWith('-');
  const [whole, frac = ''] = (negative ? amount.slice(1) : amount).split('.');
  const cents = Number(whole) * 100 + Number(frac.padEnd(2, '0'));
  return negative ? -cents : cents;
}

/** Whole cents (possibly negative) as an amount with two decimals. */
export function formatCents(cents: number): string {
  const abs = Math.abs(cents);
  return `${cents < 0 ? '-' : ''}${Math.floor(abs / 100)}.${String(abs % 100).padStart(2, '0')}`;
}

/** The sum of the counting (OPEN, PENDING and SETTLED) claims' amounts, with two decimals (a held claim
 *  still counts), leaving out the open claims of a retired person, the claims deferred as of the sheet's today, and
 *  the claims that correct another (corrections). */
export function claimed(claims: Claim[], held: Holds, today: string): string {
  return formatCents(claims.filter((c) => countsClaimed(c, held, today) && !isCorrection(c)).reduce((sum, c) => sum + toCents(c.amount), 0));
}

/** Open the given claims together, in list order; those that cannot be opened are left as they are. */
export function bulkOpen(sheetId: string, ids: number[], user: string) {
  return postJson<{ opened: number; refused: number }>(`${base(sheetId)}/claims/bulk-open`, { ids }, user);
}

/** Settle the given claims together, in list order, each as a single settle would (one a clerk
 *  settles above the clerk limit goes PENDING and counts as settled); those that cannot be settled are left as they are. */
export function bulkSettle(sheetId: string, ids: number[], user: string) {
  return postJson<{ settled: number; refused: number }>(`${base(sheetId)}/claims/bulk-settle`, { ids }, user);
}

/** Move the given claims to another person together, in list order, each as a single reassign would;
 *  those that cannot be moved are left as they are. */
export function bulkReassign(sheetId: string, ids: number[], personId: number, user: string) {
  return postJson<{ reassigned: number; refused: number }>(`${base(sheetId)}/claims/bulk-reassign`, { ids, personId }, user);
}

/** Re-date the given claims together, in list order, each as a single re-date would;
 *  those that cannot be re-dated are left as they are. */
export function bulkRedate(sheetId: string, ids: number[], date: string, user: string) {
  return postJson<{ redated: number; refused: number }>(`${base(sheetId)}/claims/bulk-redate`, { ids, date }, user);
}

/** Void the given claims together, in list order, each as a single void from its row would, with the
 *  reason chosen from the sheet's list; those that cannot be voided are left as they are. */
export function bulkVoid(sheetId: string, ids: number[], reason: string, user: string) {
  return postJson<{ voided: number; refused: number }>(`${base(sheetId)}/claims/bulk-void`, { ids, reason: reason || null }, user);
}

/** Paste lines of name,amount,date,note: a DRAFT claim per line, all or none; how many were added. */
export function pasteClaims(sheetId: string, text: string, user: string) {
  return postJson<{ added: number }>(`${base(sheetId)}/claims/paste`, { text }, user);
}
