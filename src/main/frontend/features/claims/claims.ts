import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { leavesOut } from '../people/people';
import type { Person } from '../people/people';
import { hundredths, showHundredths } from '../rates/rates';

/** A claim; `amount` is a decimal string with exactly two decimals, `date` is yyyy-mm-dd. */
export type Claim = { id: number; personId: number; amount: string; date: string; note: string; status: ClaimStatus;
  /** The claim's number, given when it is opened and kept if it is voided; null for a draft: a
   *  sheet-wide number ("1") or, under period numbering, one within its period ("P1-1", "X-1"). */
  number: string | null;
  /** The due fixed when the claim was settled (two decimals); null while its due is live. */
  settledDue: string | null;
  /** The user who opened the claim, kept when it is voided; null for a draft. */
  openedBy: string | null;
  editedBy: string | null;
  /** The number of the bulk-settle batch that settled the claim; null when not settled by one. */
  settleBatch: number | null;
  /** When the claim was added (a stamp that only grows); null for a claim added before claims were
   *  stamped. A forward-only rate applies only to claims added after it was saved. */
  added: number | null;
  /** Whether the person's last statement bound the claim: it then shows and totals `statedDue`. */
  stated: boolean;
  /** The figure the last statement bound the claim to (two decimals); null when it had none. */
  statedDue: string | null;
  /** The late charge the last statement bound the claim to, as shown then (two decimals): while bound
   *  and open the claim bears it instead of one following the sheet's today; null when none. */
  statedLate: string | null;
  /** For a correction (a negative amount), the number of the settled claim it corrects; else null. */
  corrects: string | null;
  /** The claim's external reference, unique on its sheet without regard to case; null for none. */
  ref: string | null;
  /** The claim's tags: trimmed, lower-cased, without repeats, sorted. */
  tags: string[];
  /** The claim's due-by (yyyy-mm-dd), fixed when it was created from the terms of its person's
   *  grade on its date; it does not change when the terms or the claim's date change later. A steward may set it directly
   *  (DRAFT, OPEN or PENDING); a due-by set so stays as set when a holiday is added later. */
  dueBy: string;
  /** The claim's status log, oldest first: one line per status it has had. */
  log: ClaimLogLine[];
  /** Whether the claim is deferred on the sheet's today: a deferred-until date after it, and not
   *  bound by a statement (a bound claim's deferral takes effect only once the binding ends).
   *  A deferred claim counts in no total, is not overdue and cannot be settled. */
  deferred: boolean;
  /** The date the claim was last deferred until (yyyy-mm-dd), kept once it has passed; null when never deferred. */
  deferredUntil: string | null;
  /** Whether a steward waived the claim's late charge: it then bears none, whatever its overdue state. */
  waived: boolean;
  /** Whether the claim is held. A hold no longer takes the claim out of any total. */
  held: boolean;
  /** How many proofs the claim has been given. */
  proofs: number;
  /** How many of the claim's proofs are receipts. */
  proofReceipts: number;
  /** How many of the claim's proofs are photos. */
  proofPhotos: number;
  /** For a claim split off another, the number of the claim it was split from; else null. */
  splitFrom: string | null;
  /** The user whose open editor locks the claim for everyone else; null when it is not locked.
   *  The lock is released when that editor is saved or cancelled, or the sheet's today changes. */
  lockedBy: string | null;
  /** Whether the claim was added while its period was soft-closed. */
  lateEntry: boolean;
  /** The last sheet's today a reminder was written for the claim (yyyy-mm-dd); null when never reminded. */
  remindedOn: string | null;
  /** The reason the claim was voided with, from the sheet's list; null when voided without one or not void. */
  voidReason: string | null;
  /** The claim's comments, oldest first. */
  comments: ClaimComment[];
  /** The claim's lines, in the order added; with lines, its amount is their total. */
  lines: ClaimLine[];
  /** The people the claim is shared with, in the order shared, each with their share (a percent,
   *  two decimals): each holds that part of the claim's due; its own person keeps the rest. */
  shares: ClaimShare[];
  /** The user a steward assigned the claim to while in REVIEW; null when never assigned. */
  reviewAssignee: string | null;
};

/** A holder of a part of a claim: the person and their share (two decimals). */
export type ClaimShare = { personId: number; share: string };

/** A line of a claim: its label, quantity and unit amount (two decimals). */
export type ClaimLine = { label: string; qty: number; unit: string };

/** A comment on a claim: who wrote it, the sheet's today when they did (yyyy-mm-dd), and its text. */
export type ClaimComment = { by: string; on: string; text: string };

/** A line of a claim's status log: the status, who gave it, the sheet's today when they did, and
 *  the claim's due as it was then (two decimals, or null when n/a). */
export type ClaimLogLine = { status: ClaimStatus; by: string; on: string; due: string | null };

/** A claim's status: DRAFT → OPEN → SETTLED; DRAFT, OPEN or PENDING → VOID. A clerk settling
 *  above the clerk limit sends an OPEN claim to PENDING; a steward approves it (→ SETTLED) or
 *  rejects it (→ OPEN). A steward may void a SETTLED claim within 7 days of its settlement. A DRAFT
 *  may be DELETED (it counts nowhere), and restored to DRAFT on the sheet-today it was deleted.
 *  Opening a DRAFT whose due is above the review threshold in force on its date sends it to REVIEW
 *  (no number yet, counts in no total, cannot be edited, settled or split, can be voided); a
 *  steward's review makes it OPEN. */
export type ClaimStatus = 'DRAFT' | 'OPEN' | 'PENDING' | 'SETTLED' | 'VOID' | 'DELETED' | 'REVIEW';

/** Whether a claim is open: OPEN, or PENDING a steward's approval. An open claim goes overdue,
 *  bears the late charge and is taken out of the totals by a hold. */
export const isOpen = (c: Claim): boolean => c.status === 'OPEN' || c.status === 'PENDING';

/** Whether a claim counts toward claimed, due and every total: OPEN, PENDING and SETTLED do. */
export const counts = (c: Claim): boolean => isOpen(c) || c.status === 'SETTLED';

/** Whether a claim is bound by its person's last statement now, whatever its status: it then
 *  shows and totals the figure the statement bound it to. */
export const boundByStatement = (c: Claim): boolean => c.stated;

/** Whether a claim counts toward its person's live totals (and the sheet's and a period's): as
 *  {@link counts}, except that a deferred claim does not, nor does an open claim not bound by a
 *  statement whose person's retirement date is reached. A hold (the person's or the claim's) takes
 *  nothing out of the totals. */
export const countsFor = (c: Claim, person: Person | undefined): boolean =>
  counts(c) && !c.deferred && !(isOpen(c) && !boundByStatement(c) && (person !== undefined && leavesOut(person, c.date)));

/** Whether a claim counts toward its person's claimed (and the sheet's claimed-total): as
 *  {@link countsFor}: a deferred claim, or an open claim not bound by a statement whose person's
 *  retirement date is reached, does not count; a hold takes nothing out. */
export const countsForClaimed = (c: Claim, person: Person | undefined): boolean =>
  counts(c) && !c.deferred && !(isOpen(c) && !boundByStatement(c) && person !== undefined && person.retiredNow === true);

/** The status a claim had at the end of a day (yyyy-mm-dd), as its status log records it (the log's
 *  dates are the sheet's today when each change was made): the last line on or before the day; null
 *  when the claim was added after it. A claim with no log at all is taken at its status now. */
export function statusAsOf(c: Claim, day: string): ClaimStatus | null {
  if (!c.log || c.log.length === 0) return c.status;
  let status: ClaimStatus | null = null;
  for (const line of c.log) {
    if (line.on <= day) status = line.status;
  }
  return status;
}

/** Whether a claim counts toward its person's figure for a period ending on {@code day}: by the
 *  status it had at the end of that day ({@link statusAsOf}) — OPEN, PENDING and SETTLED do — and,
 *  as the live rules say, not while deferred, nor a claim open then and now, dated within one of its
 *  person's retirement date reached and not bound by a statement. A hold takes nothing out. */
export function countsAsOf(c: Claim, person: Person | undefined, day: string): boolean {
  const status = statusAsOf(c, day);
  if (status !== 'OPEN' && status !== 'PENDING' && status !== 'SETTLED') return false;
  if (c.deferred) return false;
  // A retirement leaves out, as the live rules say, a claim open now (and then) and not bound by a
  // statement: one since settled or voided is no longer left out.
  const open = (status === 'OPEN' || status === 'PENDING') && isOpen(c);
  return !(open && !boundByStatement(c) && (person !== undefined && leavesOut(person, c.date)));
}

/** The query key for the sheet's claims; loading the sheet resets everything under ['sheet', id]. */
export const claimsKey = (sheetId: string) => ['sheet', sheetId, 'claims'] as const;

/** Every tag ever used on the sheet, sorted. Kept under the claims' key, so it is re-read with them. */
export function useSheetTags(sheetId: string) {
  return useQuery({
    queryKey: [...claimsKey(sheetId), 'tags'] as const,
    queryFn: () => getJson<string[]>(`/api/sheets/${encodeURIComponent(sheetId)}/tags`),
  });
}

/** The query for every claim on the sheet, newest first. */
export const claimsQuery = (sheetId: string) => ({
  queryKey: claimsKey(sheetId),
  queryFn: () => getJson<Claim[]>(`/api/sheets/${encodeURIComponent(sheetId)}/claims`),
});

/** Every claim on the sheet, newest first. */
export function useClaims(sheetId: string) {
  return useQuery(claimsQuery(sheetId));
}

/** An amount as entered: 0 or more, with up to two decimals. */
export const AMOUNT = /^\d+(\.\d{1,2})?$/;

/** A claim's amount as entered on the claim form, with up to two decimals; a negative amount is a
 *  correction. */
export const CLAIM_AMOUNT = /^-?\d+(\.\d{1,2})?$/;

/** A claim number as entered for the claim a correction corrects: blank, a whole number, or a
 *  period number (a period's name or X, a dash, and a whole number). */
export const CLAIM_NUMBER = /^(\d+|\S+-\d+)?$/;

/** Add up two-decimal amounts exactly (in cents) and show the sum with two decimals. */
export function sumAmounts(amounts: string[]): string {
  return showHundredths(amounts.reduce((acc, a) => acc + hundredths(a), 0n));
}
