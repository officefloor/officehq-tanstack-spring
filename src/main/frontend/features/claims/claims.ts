import { useQuery } from '@tanstack/react-query';
import { asUser, getJson, postJson, putJson } from '../../api/http';
import { dueCents, hundredths, rateOn, roundCents, type Rate } from '../rates/rates';
import { gradeOn, type GradeFrom } from '../people/people';
import { useCurrentUser } from '../session/session';
import { sheetKey } from '../sheet/sheet';

/** A claim's status: DRAFT when added, then OPEN, then SETTLED; a DRAFT, OPEN or PENDING claim may be
 *  VOID, and a steward may void a SETTLED claim within 7 days of its settlement. A claim takes its number when settled (or approved); a void keeps it. A clerk's settle above the clerk limit leaves it PENDING until a steward approves it
 *  (SETTLED) or rejects it (back to OPEN). A DRAFT claim may be DELETED (counting nowhere) and restored
 *  to a DRAFT on the sheet's today it was deleted. A claim whose due is above the review threshold in
 *  force on its date goes to REVIEW when opened (counting in no total) until a steward
 *  reviews it (OPEN). */
export type ClaimStatus = 'DRAFT' | 'OPEN' | 'PENDING' | 'SETTLED' | 'VOID' | 'DELETED' | 'REVIEW';
/** A status change a claim's buttons ask for; the server refuses one its status does not allow. */
export type ClaimAction = 'open' | 'settle' | 'void' | 'approve' | 'reject' | 'resettle' | 'delete' | 'restore' | 'review';

/** Whether a REVIEW claim is late: its review day plus the sheet's review SLA days (null: none)
 *  is before the sheet's today. */
export function isReviewLate(c: { status: string; reviewOn?: string | null }, sla: number | null | undefined, today: string): boolean {
  if (c.status !== 'REVIEW' || sla == null || !c.reviewOn || today === '') return false;
  const d = new Date(`${c.reviewOn}T00:00:00Z`);
  d.setUTCDate(d.getUTCDate() + sla);
  return d.toISOString().slice(0, 10) < today;
}

/** Whether a PENDING claim is late: its pending day plus the sheet's pending SLA days (null: none)
 *  is before the sheet's today. */
export function isPendingLate(c: { status: string; pendingOn?: string | null }, sla: number | null | undefined, today: string): boolean {
  if (c.status !== 'PENDING' || sla == null || !c.pendingOn || today === '') return false;
  const d = new Date(`${c.pendingOn}T00:00:00Z`);
  d.setUTCDate(d.getUTCDate() + sla);
  return d.toISOString().slice(0, 10) < today;
}

/** Whether a claim is open in every total: OPEN or PENDING (it goes overdue and bears the late charge). */
export function isOpen(c: { status: string }): boolean {
  return c.status === 'OPEN' || c.status === 'PENDING';
}

/** A claim as the store holds it: the amount with two decimals, the date as YYYY-MM-DD, and the due
 *  fixed when it was settled (null while its due is live: not settled, or settled with no rate), and
 *  who opened it (null while a draft; that user may not settle it). */
export type Claim = {
  id: number; personId: number; amount: string; date: string; note: string; status: ClaimStatus; number: string | null;
  settledDue: string | null; openedBy: string | null;
  /** The id the claim was added with (a split carries its original's): a forward-only rate applies
   *  to it only when this is above the rate's forwardAfter. */
  addedSeq?: number | null;
  /** The number of the bulk settle batch that settled it (null: settled one at a time, or not settled). */
  settleBatch?: number | null;
  /** Who last edited it (null if never); like its opener, that user may not settle or approve it. */
  editedBy?: string | null;
  /** Whether the person's last statement bound the claim, and the figure it bound it to (null: n/a). */
  stated: boolean; statedDue: string | null;
  /** The number of the SETTLED claim this correction (a negative amount) corrects; null otherwise. */
  corrects: string | null;
  /** The claim's external reference (trimmed); null when none. Unique on the sheet, ignoring case. */
  ref: string | null;
  /** The claim's tags: lower-cased, without repeats, sorted; empty when none. */
  tags: string[];
  /** The claim's due-by (YYYY-MM-DD): fixed when it was created, from the terms of its person's
   *  grade in force on its date; it does not move when the terms or its date change later. */
  dueBy: string;
  /** The date that decides how its live figures round: its own date, or for a correction the date
   *  of the claim it corrects. */
  roundingDate: string;
  /** Its status log, oldest first: one line per status it has had, as
   *  "<STATUS> by <user> on <date> due=<due>" (the due as computed at that moment). */
  log: string[];
  /** Whether the claim is deferred on the sheet's today (OPEN, deferred to a date after it): it then
   *  counts in no total, is not overdue and cannot be settled. Never while a statement binds it: the
   *  deferral takes effect only once the binding ends (a claim settled while bound is then deferred
   *  again until its date). */
  deferred: boolean;
  /** The date it was last deferred until (YYYY-MM-DD), kept once passed; null if never deferred. */
  deferredUntil: string | null;
  /** How many proofs the claim has (raised by one at a time). A claim whose due is above the
   *  sheet's proof threshold in force on its date cannot be settled or approved while it has none. */
  proofs: number;
  /** How many of its proofs are receipts (the kind when none is chosen). */
  proofReceipts?: number;
  /** How many of its proofs are photos. */
  proofPhotos?: number;
  /** The number of the claim this one was split off; null unless made by a split. */
  splitFrom: string | null;
  /** The user whose open editor holds this draft locked against other users' edits; null when none. */
  lockedBy: string | null;
  /** Whether the claim was added while its period was soft-closed. */
  lateEntry: boolean;
  /** The sheet's today on which a reminder was last written for it (YYYY-MM-DD); null if never. */
  reminded: string | null;
  /** The sheet's today on which it last went to REVIEW (its review day, YYYY-MM-DD); null if never. */
  reviewOn?: string | null;
  /** The sheet's today on which it last went to PENDING (its pending day, YYYY-MM-DD); null if never. */
  pendingOn?: string | null;
  /** The user a steward assigned its review to; null if never assigned. */
  reviewAssignee?: string | null;
  /** Whether a steward waived its late charge: it then bears none, overdue or not. */
  waived?: boolean;
  /** Whether the claim is held: while OPEN or PENDING and not bound by a statement it counts in no
   *  live total, as a held person's claims do. */
  held?: boolean;
  /** The reason it was voided with, from the sheet's list; null when voided without one. */
  voidReason: string | null;
  /** Its comments, oldest first, as "<user> on <date>: <text>". */
  comments: string[];
  /** Its lines, oldest first, as "<label> <qty> x <unit>"; a claim with lines has their total as its amount. */
  lines: string[];
  /** The people it is shared with, in the order they were added, each with their share percent
   *  (two decimals): each holds that part of its due (see sharePartCents). */
  shares?: ClaimShare[];
};
/** A holder of a share of a claim: the person and their share percent (two decimals). */
export type ClaimShare = { personId: number; share: string };
/** What the claim form submits; a blank date takes the sheet's today (decided by the server). */
export type ClaimInput = { amount: string; date: string; note: string; corrects: string; ref: string; tags: string };

/** Under the sheet's key, so loading the sheet re-reads its claims. */
export const claimsKey = (sheetId: string) => [...sheetKey(sheetId), 'claims'] as const;

const sheetBase = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}`;

const body = (c: ClaimInput) => ({
  amount: c.amount.trim() === '' ? null : c.amount.trim(),
  date: c.date.trim() === '' ? null : c.date.trim(),
  note: c.note,
  corrects: c.corrects.trim() === '' ? null : c.corrects.trim(),
  ref: c.ref.trim() === '' ? null : c.ref.trim(),
  tags: c.tags,
});

export function addClaim(sheetId: string, personId: number, c: ClaimInput, user: string): Promise<Claim> {
  return postJson<Claim>(`${sheetBase(sheetId)}/people/${personId}/claims`, body(c), asUser(user));
}

/** What the quick-add bar submits: a person's name and a claim's amount. */
export type QuickAddInput = { name: string; amount: string };

/** Adds a DRAFT claim for the named person (created with grade A when not on the sheet). */
export function quickAddClaim(sheetId: string, q: QuickAddInput, user: string): Promise<Claim> {
  return postJson<Claim>(`${sheetBase(sheetId)}/quick-add`,
    { name: q.name, amount: q.amount.trim() === '' ? null : q.amount.trim() }, asUser(user));
}

export function updateClaim(sheetId: string, id: number, c: ClaimInput, user: string): Promise<Claim> {
  return putJson<Claim>(`${sheetBase(sheetId)}/claims/${id}`, body(c), asUser(user));
}

/** Opens the claim's editor for the user, locking it against other users' edits; refused for a
 *  claim that cannot be edited, one locked by another user, and a viewer. */
export function lockClaimForEdit(sheetId: string, id: number, user: string): Promise<Claim> {
  return postJson<Claim>(`${sheetBase(sheetId)}/claims/${id}/edit`, {}, asUser(user));
}

/** Cancels the user's editor on the claim, releasing the lock the user holds on it. */
export function unlockClaimForEdit(sheetId: string, id: number, user: string): Promise<Claim> {
  return postJson<Claim>(`${sheetBase(sheetId)}/claims/${id}/cancel`, {}, asUser(user));
}

export function changeClaimStatus(sheetId: string, id: number, action: ClaimAction, user: string, reason = ''): Promise<Claim> {
  return postJson<Claim>(`${sheetBase(sheetId)}/claims/${id}/${action}`,
    action === 'reject' ? { reason } : action === 'void' ? { reason: reason === '' ? null : reason }
      : action === 'settle' ? { on: reason === '' ? null : reason } : {}, asUser(user));
}

/** Defers an OPEN claim until a date after the sheet's today ('' is sent as none, which is refused). */
/** Raises the claim's proofs count by one, of the kind ('' when none is chosen: a receipt). */
export function addClaimProof(sheetId: string, id: number, kind: string, user: string): Promise<Claim> {
  return postJson<Claim>(`${sheetBase(sheetId)}/claims/${id}/proof`, { kind: kind === '' ? null : kind }, asUser(user));
}

/** Adds a comment to a claim (a blank one is refused by the server). */
export function addClaimComment(sheetId: string, id: number, text: string, user: string): Promise<Claim> {
  return postJson<Claim>(`${sheetBase(sheetId)}/claims/${id}/comments`, { text }, asUser(user));
}

/** What a claim's line form submits. */
export type ClaimLineInput = { label: string; qty: string; unit: string };

/** Adds a line to a DRAFT claim; its amount becomes the total of its lines. */
export function addClaimLine(sheetId: string, id: number, l: ClaimLineInput, user: string): Promise<Claim> {
  return postJson<Claim>(`${sheetBase(sheetId)}/claims/${id}/lines`, {
    label: l.label,
    qty: l.qty.trim() === '' ? null : l.qty.trim(),
    unit: l.unit.trim() === '' ? null : l.unit.trim(),
  }, asUser(user));
}

/** Writes a reminder for an OPEN or PENDING claim, once per sheet's today. */
/** The claim's timeline: the audit lines about it, newest first, as the audit file holds them. */
export function fetchClaimTimeline(sheetId: string, id: number, user: string): Promise<string[]> {
  return getJson<string[]>(`${sheetBase(sheetId)}/claims/${id}/timeline`, asUser(user));
}

/** Holds an OPEN or PENDING claim, or releases a held one. */
export function holdClaim(sheetId: string, id: number, user: string): Promise<Claim> {
  return postJson<Claim>(`${sheetBase(sheetId)}/claims/${id}/hold`, {}, asUser(user));
}

/** A steward waives an OPEN or PENDING claim's late charge. */
export function waiveClaim(sheetId: string, id: number, user: string): Promise<Claim> {
  return postJson<Claim>(`${sheetBase(sheetId)}/claims/${id}/waive`, {}, asUser(user));
}

/** A steward assigns a REVIEW claim's review to a user (blank is refused by the server). */
export function assignClaimReview(sheetId: string, id: number, assignee: string, user: string): Promise<Claim> {
  return postJson<Claim>(`${sheetBase(sheetId)}/claims/${id}/review-assign`, { user: assignee }, asUser(user));
}

export function remindClaim(sheetId: string, id: number, user: string): Promise<Claim> {
  return postJson<Claim>(`${sheetBase(sheetId)}/claims/${id}/remind`, {}, asUser(user));
}

export function deferClaim(sheetId: string, id: number, until: string, user: string): Promise<Claim> {
  return postJson<Claim>(`${sheetBase(sheetId)}/claims/${id}/defer`,
    { until: until.trim() === '' ? null : until.trim() }, asUser(user));
}

/** A steward re-dates an OPEN or PENDING claim ('' is sent as none, which is refused). */
export function redateClaim(sheetId: string, id: number, date: string, user: string): Promise<Claim> {
  return postJson<Claim>(`${sheetBase(sheetId)}/claims/${id}/redate`,
    { date: date.trim() === '' ? null : date.trim() }, asUser(user));
}

/** A steward sets a DRAFT, OPEN or PENDING claim's due-by directly ('' is sent as none, which is refused). */
export function setClaimDueBy(sheetId: string, id: number, dueBy: string, user: string): Promise<Claim> {
  return postJson<Claim>(`${sheetBase(sheetId)}/claims/${id}/due-by`,
    { dueBy: dueBy.trim() === '' ? null : dueBy.trim() }, asUser(user));
}

/** Splits an amount off an OPEN claim into a new OPEN claim; answers the new claim. */
export function splitClaim(sheetId: string, id: number, amount: string, user: string): Promise<Claim> {
  return postJson<Claim>(`${sheetBase(sheetId)}/claims/${id}/split`,
    { amount: amount.trim() === '' ? null : amount.trim() }, asUser(user));
}

/** Part-settles an OPEN claim: splits the amount off and settles the new claim at once; answers it. */
export function settleClaimPart(sheetId: string, id: number, amount: string, user: string): Promise<Claim> {
  return postJson<Claim>(`${sheetBase(sheetId)}/claims/${id}/settle-part`,
    { amount: amount.trim() === '' ? null : amount.trim() }, asUser(user));
}

/** Shares a claim with another person on the sheet ('' is sent as none, which is refused). */
export function shareClaim(sheetId: string, id: number, personId: number, share: string, user: string): Promise<Claim> {
  return postJson<Claim>(`${sheetBase(sheetId)}/claims/${id}/share`,
    { personId, share: share.trim() === '' ? null : share.trim() }, asUser(user));
}

/** A steward moves a DRAFT, OPEN or PENDING claim to another person on the sheet. */
export function reassignClaim(sheetId: string, id: number, personId: number, user: string): Promise<Claim> {
  return postJson<Claim>(`${sheetBase(sheetId)}/claims/${id}/reassign`, { personId }, asUser(user));
}

/** How many pasted lines went through (added or updated, and opened). */
export type PasteResult = { added: number };

/** Adds (or updates a matching DRAFT) and opens a claim per pasted line (name,amount,date,note), or none when any line is refused. */
export function pasteClaims(sheetId: string, text: string, user: string): Promise<PasteResult> {
  return postJson<PasteResult>(`${sheetBase(sheetId)}/claims/paste`, { text }, asUser(user));
}

/** How many of the selected claims a bulk open opened and how many it refused (left as they were). */
export type BulkOpenResult = { opened: number; refused: number };

/** Opens each selected claim that can be opened, in list order. */
export function bulkOpenClaims(sheetId: string, ids: number[], user: string): Promise<BulkOpenResult> {
  return postJson<BulkOpenResult>(`${sheetBase(sheetId)}/claims/open`, { ids }, asUser(user));
}

/** How many of the selected claims a bulk move moved and how many it refused (left as they were). */
export type BulkReassignResult = { reassigned: number; refused: number };

/** Moves each selected claim that can be moved to the person, in list order, exactly as its Move button would. */
export function bulkReassignClaims(sheetId: string, ids: number[], personId: number, user: string): Promise<BulkReassignResult> {
  return postJson<BulkReassignResult>(`${sheetBase(sheetId)}/claims/reassign`, { ids, personId }, asUser(user));
}

/** How many of the selected claims a bulk re-date re-dated and how many it refused (left as they were). */
export type BulkRedateResult = { redated: number; refused: number };

/** Re-dates each selected claim that can be re-dated, in list order, exactly as its Re-date button
 *  would ('' is sent as none, which refuses every claim). */
export function bulkRedateClaims(sheetId: string, ids: number[], date: string, user: string): Promise<BulkRedateResult> {
  return postJson<BulkRedateResult>(`${sheetBase(sheetId)}/claims/redate`,
    { ids, date: date.trim() === '' ? null : date.trim() }, asUser(user));
}

/** How many of the selected claims a bulk void voided and how many it refused (left as they were). */
export type BulkVoidResult = { voided: number; refused: number };

/** Voids each selected claim that can be voided, in list order, exactly as its Void button would,
 *  with the reason from the sheet's list ('' is sent as none). */
export function bulkVoidClaims(sheetId: string, ids: number[], reason: string, user: string): Promise<BulkVoidResult> {
  return postJson<BulkVoidResult>(`${sheetBase(sheetId)}/claims/void`,
    { ids, reason: reason === '' ? null : reason }, asUser(user));
}

/** How many of the selected claims a bulk settle settled (PENDING counts) and how many it refused. */
export type BulkSettleResult = { settled: number; refused: number };

/** Settles each selected claim that can be settled, in list order, exactly as its Settle button would. */
export function bulkSettleClaims(sheetId: string, ids: number[], user: string): Promise<BulkSettleResult> {
  return postJson<BulkSettleResult>(`${sheetBase(sheetId)}/claims/settle`, { ids }, asUser(user));
}

/** Whether a claim counts toward claimed, due-total and every total: only OPEN, PENDING and SETTLED do. */
export function counts(c: Claim): boolean {
  return isOpen(c) || c.status === 'SETTLED';
}

/** Every tag ever used on the sheet's claims, under the sheet's key so loading the sheet re-reads them. */
export const tagsKey = (sheetId: string) => [...sheetKey(sheetId), 'tags'] as const;

/** Every tag ever used on the sheet's claims, in tag order. */
export function useSheetTags(sheetId: string) {
  const [user] = useCurrentUser();
  return useQuery({
    queryKey: tagsKey(sheetId),
    queryFn: () => getJson<string[]>(`${sheetBase(sheetId)}/tags`, asUser(user)),
    enabled: sheetId !== '' && user !== '',
  });
}

/** Every claim on the sheet, newest first. */
export function useClaims(sheetId: string) {
  const [user] = useCurrentUser();
  return useQuery({
    queryKey: claimsKey(sheetId),
    queryFn: () => getJson<Claim[]>(`${sheetBase(sheetId)}/claims`, asUser(user)),
    enabled: sheetId !== '' && user !== '',
  });
}

/** An amount ("12.34") in whole cents, so sums are exact. */
function cents(amount: string): number {
  return Math.round(Number(amount) * 100);
}

/** The sum of the counted (OPEN, PENDING and SETTLED) claims' amounts, leaving out corrections
 *  (claims that correct another), with two decimals. */
export function claimed(claims: Claim[]): string {
  return (claims.filter((c) => counts(c) && c.corrects == null).reduce((sum, c) => sum + cents(c.amount), 0) / 100).toFixed(2);
}

/** A dated setting in cents (or hundredths): the value in force on a date (YYYY-MM-DD). */
export type DatedCents = (date: string) => bigint;

/** What an OPEN claim's late charge depends on: the sheet's today
 *  (YYYY-MM-DD; '' while unknown) and the late percent in hundredths in force on a date; and the rounding policy date
 *  in force (the setting, or the sheet's today when it is blank; '' while unknown); and a grade's
 *  grace days in force on a date (0: none). */
export type LateTerms = { today: string; pct: DatedCents; policyDate: string; grace: (grade: string, date: string) => number;
  /** The rounding mode in force on a date: 'half-up', 'half-even', or '' (none: the policy date rules). */
  rounding?: (date: string) => string };

/** Whether a claim's live figures round half up: by the rounding mode in force on its rounding
 *  date when there is one; else its rounding date is before the policy date (on or after it they
 *  round half to even). */
export function roundsHalfUp(c: Claim, late: LateTerms): boolean {
  const mode = late.rounding?.(c.roundingDate ?? c.date) ?? '';
  if (mode === 'half-up') return true;
  if (mode === 'half-even') return false;
  return late.policyDate !== '' && (c.roundingDate ?? c.date) < late.policyDate;
}

/** How many days make one late period. */
const LATE_PERIOD_DAYS = 30;

const dayNumber = (date: string) => {
  const [y, m, d] = date.split('-').map(Number);
  return Date.UTC(y, m - 1, d) / 86_400_000;
};

const dateOf = (day: number) => new Date(day * 86_400_000).toISOString().slice(0, 10);

/** The date a claim is late from: its due-by plus the grace days in force on the claim's date for
 *  its person's grade in force on that date (none: its due-by). The due-by shown is unchanged. */
export function lateFrom(c: Claim, grades: GradeFrom[], late: LateTerms): string {
  const grace = late.grace(gradeOn(grades, c.date), c.date);
  return grace > 0 ? dateOf(dayNumber(c.dueBy) + grace) : c.dueBy;
}

/** The late charge in cents on an OPEN claim with this figure: for every full 30 days past its late-from
 *  date (see lateFrom: the due-by plus any grace)
 *  up to the sheet's today, the late percent in force on that boundary date (the due-by plus 30, 60,
 *  90 ... days, counted from the late-from date) of the figure plus the charges of the boundaries
 *  before it (compounding), each rounded like its due (see roundsHalfUp), added up; a boundary
 *  whose percent is 0.00 adds nothing. */
export function lateCents(c: Claim, figure: bigint, grades: GradeFrom[], late: LateTerms): bigint {
  // A correction (a negative figure) takes no late charge.
  // A waived claim bears no late charge, whatever its overdue state.
  if (!isOpen(c) || c.waived || c.deferred || late.today === '' || figure < 0n) return 0n;
  const due = dayNumber(lateFrom(c, grades, late));
  const days = dayNumber(late.today) - due;
  const periods = days <= 0 ? 0 : Math.floor(days / LATE_PERIOD_DAYS);
  const halfUp = roundsHalfUp(c, late);
  let charge = 0n;
  for (let k = 1; k <= periods; k++) {
    const pct = late.pct(dateOf(due + k * LATE_PERIOD_DAYS));
    if (pct !== 0n) charge += roundCents((figure + charge) * pct, halfUp);
  }
  return charge;
}

/** A claim's figure in cents: the due fixed when it was settled, else the due its person's last
 *  statement bound it to (as shown then, late charge included), else live at the rate in force on the claim's date for the person's grade in
 *  force on that date (n/a without a rate). No floor: it is applied in claimDueCents, before the late charge. */
function figureCents(c: Claim, rates: Rate[] | undefined, grades: GradeFrom[], late: LateTerms): bigint | undefined {
  if (c.settledDue != null) return hundredths(c.settledDue);
  if (c.stated) return c.statedDue != null ? hundredths(c.statedDue) : undefined;
  return dueCents(c.amount, rateOn(rates, gradeOn(grades, c.date), c.date, c.addedSeq ?? c.id), roundsHalfUp(c, late));
}

/** A claim's due in cents: the due fixed when it was settled, else its floored figure (the greater of
 *  the sheet's floor in force on the claim's date and its figure, see figureCents) with the late charge
 *  worked out on that floored figure on top while it is OPEN and overdue. A statement binds the due as
 *  shown (the floored figure, late charge included): while bound,
 *  the claim's due is that figure and no longer follows the sheet's today. A correction (a negative
 *  amount) has no floor and no late charge. */
export function claimDueCents(c: Claim, rates: Rate[] | undefined, grades: GradeFrom[], floor: DatedCents, late: LateTerms): bigint | undefined {
  if (c.settledDue != null) return hundredths(c.settledDue);
  if (c.stated) return c.statedDue != null ? hundredths(c.statedDue) : undefined;
  const figure = figureCents(c, rates, grades, late);
  if (figure === undefined) return undefined;
  if (c.amount.trim().startsWith('-')) return figure;
  const min = floor(c.date);
  const floored = figure < min ? min : figure;
  return floored + lateCents(c, floored, grades, late);
}


/** Whether a claim is overdue: OPEN or PENDING, not deferred, and its late-from date (its due-by
 *  plus any grace; see lateFrom) is before the sheet's today. */
export function isOverdue(c: Claim, grades: GradeFrom[], late: LateTerms): boolean {
  return isOpen(c) && !c.deferred && late.today !== '' && lateFrom(c, grades, late) < late.today;
}

/** How many of the claims are overdue, and the sum of their dues in cents (a claim with no figure
 *  is skipped). Pass only the claims that count (see liveClaims). */
export function overdue(claims: Claim[], terms: LateTerms, gradesOf: (c: Claim) => GradeFrom[],
  dueOf: (c: Claim) => bigint | undefined): { count: number; cents: bigint } {
  const late = claims.filter((c) => counts(c) && isOverdue(c, gradesOf(c), terms));
  return { count: late.length, cents: late.reduce((sum, c) => sum + (dueOf(c) ?? 0n), 0n) };
}

/** The cap in force on a date in cents (undefined: no cap then), and the sheet's today. */
export type DatedCap = { on: (date: string) => bigint | undefined; today: string };

/** A person's cap: the one in force on the date of their latest claim that counts (none: the
 *  sheet's today). Pass their claims that count (see liveClaims). */
export function personCapCents(cap: DatedCap | undefined, own: Claim[]): bigint | undefined {
  if (cap === undefined) return undefined;
  let latest: string | undefined;
  for (const c of own) {
    if (counts(c) && (latest === undefined || c.date > latest)) latest = c.date;
  }
  return cap.on(latest ?? cap.today);
}

/** A due-total as it counts: at most the person's cap (see personCapCents; none: no cap); n/a
 *  (undefined) is not capped. */
export function cappedCents(due: bigint | undefined, datedCap: DatedCap | undefined, cutCents: bigint = 0n,
  own: Claim[] = []): bigint | undefined {
  const cap = personCapCents(datedCap, own);
  if (due === undefined || cap === undefined) return due;
  // The cap covers the due-total plus the cut total: the due-total is held to the cap less the cut
  // total, not below 0.00.
  const room = cap - cutCents > 0n ? cap - cutCents : 0n;
  return due <= room ? due : room;
}

/** A holder's part in cents of a claim's due: the due times the share divided by 100, rounded half to even. */
export function sharePartCents(dueCents: bigint, share: string): bigint {
  const n = dueCents * hundredths(share);
  const d = 10000n;
  let q = n / d;
  const r = n - q * d;
  const twice = 2n * (r < 0n ? -r : r);
  const step = n < 0n ? -1n : 1n;
  if (twice > d || (twice === d && q % 2n !== 0n)) q += step;
  return q;
}

/** A holder's part in cents of a live claim: its amount times the share ÷ 100, times the rate of the
 *  holder's own grade ÷ 100, rounded like the claim (half up when `halfUp`, else half to even). */
export function holderPartCents(amount: string, share: string, pct: string, halfUp: boolean): bigint {
  const n = hundredths(amount) * hundredths(share) * hundredths(pct);
  const d = 100000000n;
  const abs = n < 0n ? -n : n;
  let q = abs / d;
  const r = abs % d;
  if (2n * r > d || (2n * r === d && (halfUp || q % 2n === 1n))) q += 1n;
  return n < 0n ? -q : q;
}

/** How shares move a person's figures, in cents: the parts they hold of others' claims less the
 *  parts others hold of theirs, split into settled and open; `holds` when they hold a part of a
 *  claim with a figure (their due-total then is no longer n/a). */
export type ShareMove = { settled: bigint; open: bigint; holds: boolean };

/** Every person's ShareMove by id, from the claims that count (see liveClaims): each counted claim
 *  with a figure (its due by its own person's grades, see claimDueCents) gives each holder their part
 *  (see sharePartCents), taken off its own person. */
export function shareMoves(claims: Claim[], gradesOf: (personId: number) => GradeFrom[] | undefined,
  rates: Rate[] | undefined, floor: DatedCents, late: LateTerms): Map<number, ShareMove> {
  const moves = new Map<number, ShareMove>();
  const move = (id: number) => {
    let m = moves.get(id);
    if (!m) moves.set(id, (m = { settled: 0n, open: 0n, holds: false }));
    return m;
  };
  for (const c of claims) {
    if (!counts(c) || !c.shares || c.shares.length === 0) continue;
    const grades = gradesOf(c.personId);
    if (!grades) continue;
    const due = claimDueCents(c, rates, grades, floor, late);
    if (due === undefined) continue;
    const key = c.status === 'SETTLED' ? 'settled' : 'open';
    for (const s of c.shares) {
      let part: bigint;
      if (c.settledDue != null) {
        // A settled claim keeps its parts as frozen: of its frozen due.
        part = sharePartCents(due, s.share);
      } else {
        const holderGrades = gradesOf(s.personId);
        const pct = holderGrades ? rateOn(rates, gradeOn(holderGrades, c.date), c.date, c.addedSeq ?? c.id) : undefined;
        // 0.00 when the holder's grade has no rate: nothing moves, and it is not a held part.
        if (pct === undefined) continue;
        part = holderPartCents(c.amount, s.share, pct, roundsHalfUp(c, late));
      }
      const holder = move(s.personId);
      holder[key] += part;
      holder.holds = true;
      move(c.personId)[key] -= part;
    }
  }
  return moves;
}

/** As shareMoves, with each claim's own person's grades from the people (a claim of someone not
 *  among them gives no part). */
export function shareMovesOf(claims: Claim[], people: { id: number; grades: GradeFrom[] }[],
  rates: Rate[] | undefined, floor: DatedCents, late: LateTerms): Map<number, ShareMove> {
  const grades = new Map(people.map((p) => [p.id, p.grades]));
  return shareMoves(claims, (id) => grades.get(id), rates, floor, late);
}

/** A person's due-total in cents: the sum of their counted claims' already-rounded figures (a claim
 *  with no figure is skipped), 0 with nothing that counts. n/a when the grade in force on the sheet's
 *  today has no rate in force then, unless a counted claim has a figure. */
export function personDueCents(own: Claim[], rates: Rate[] | undefined, grades: GradeFrom[], today: string, floor: DatedCents, late: LateTerms,
  shared?: ShareMove): bigint | undefined {
  const counted = own.filter(counts);
  if (rateOn(rates, gradeOn(grades, today), today) === undefined && !shared?.holds
    && !counted.some((c) => figureCents(c, rates, grades, late) !== undefined)) return undefined;
  const sum = counted.reduce((sum, c) => sum + (claimDueCents(c, rates, grades, floor, late) ?? 0n), 0n);
  return shared ? sum + shared.settled + shared.open : sum;
}

/** A person's due in cents of their OPEN and PENDING claims that count, split by the claim's age on
 *  the sheet's today (days from the claim's date): 0 to 30, 31 to 60, and 61 or more. A claim dated
 *  after today is 0 to 30; a claim with no figure is skipped. Pass only the claims that count (see
 *  liveClaims). */
export function agedDueCents(claims: Claim[], today: string, dueOf: (c: Claim) => bigint | undefined): [bigint, bigint, bigint] {
  const aged: [bigint, bigint, bigint] = [0n, 0n, 0n];
  for (const c of claims) {
    if (!isOpen(c)) continue;
    const age = today === '' ? 0 : dayNumber(today) - dayNumber(c.date);
    const bucket = age <= 30 ? 0 : age <= 60 ? 1 : 2;
    aged[bucket] += dueOf(c) ?? 0n;
  }
  return aged;
}

/** A person's due in cents split by status: the settled-total (their SETTLED claims that count, at
 *  their frozen figures, corrections included) and the open-total (their OPEN and PENDING claims that
 *  count). Pass only the claims that count (see liveClaims): a held, deferred or retired-and-excluded
 *  claim is left out as it is from the due-total. The two add up to the untrimmed due-total before the
 *  cap; a claim with no figure is skipped. */
export function settledOpenCents(claims: Claim[], dueOf: (c: Claim) => bigint | undefined, shared?: ShareMove): { settled: bigint; open: bigint; scored: bigint } {
  let settled = shared?.settled ?? 0n;
  let open = shared?.open ?? 0n;
  // The score's settled figures: SETTLED claims that correct nothing.
  let scored = 0n;
  for (const c of claims) {
    if (c.status === 'SETTLED') {
      const d = dueOf(c) ?? 0n;
      settled += d;
      if (c.corrects == null) scored += d;
    } else if (isOpen(c)) open += dueOf(c) ?? 0n;
  }
  return { settled, open, scored };
}

/** A person's score: their scored settled figures (see settledOpenCents: SETTLED claims that
 *  correct nothing) divided by 100, minus 5 for every
 *  overdue claim of theirs that counts, rounded half to even to a whole number. Exact: worked in
 *  cents, so 1 point is 10000 cents. */
export function personScore(settledCents: bigint, overdueCount: number): bigint {
  const n = settledCents - 50000n * BigInt(overdueCount);
  const d = 10000n;
  let q = n / d; // truncates toward zero
  const r = n - q * d;
  const twice = 2n * (r < 0n ? -r : r);
  const step = n < 0n ? -1n : 1n;
  if (twice > d || (twice === d && q % 2n !== 0n)) q += step;
  return q;
}
