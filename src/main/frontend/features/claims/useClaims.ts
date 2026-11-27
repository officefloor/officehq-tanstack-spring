import { queryOptions, useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { addDays, format, hundredths } from '../rates/useRates';
import { retiredIn, type Holds } from '../people/usePeople';

export type ClaimStatus = 'DRAFT' | 'OPEN' | 'PENDING' | 'SETTLED' | 'VOID' | 'DELETED' | 'REVIEW';

/** A claim as the store holds it; `amount` always carries two decimals. */
export type ClaimView = {
  id: number;
  /** The claim's stamp, taken when it was added: a forward-only rate applies to it only when stamped before it. */
  addedSeq?: number;
  personId: number;
  amount: string;
  date: string;
  note: string;
  status: ClaimStatus;
  /** The claim's number, given when it is opened: sheet-wide (`7`), or within its period (`P1-2`; `X-1` for
   *  a claim in no period) while period numbering is on; null while a draft. */
  number: string | null;
  /** The due fixed when the claim was settled; null while its due is live (unsettled, or settled with no rate). */
  settledDue: string | null;
  /** The user who opened the claim; null if it was never opened. */
  openedBy: string | null;
  /** Whether the person's last statement bound the claim, to `statedDue` (null: n/a). */
  stated: boolean;
  statedDue: string | null;
  /** For a correction (a negative amount): the number of the settled claim it corrects; else null. */
  corrects: string | null;
  /** The date that decides how its live figures round against the sheet's policy date: its own date,
   *  or for a correction the date of the claim it corrects. */
  roundsBy: string;
  /** The claim's due-by (YYYY-MM-DD), fixed when it was created. */
  dueBy: string;
  /** The claim's status log, oldest first: one entry per status it has had, with who gave it, the
   *  sheet's today then (YYYY-MM-DD) and its due as computed then (null: n/a). */
  log: ClaimLogEntry[];
  /** Whether a steward waived the claim's late charge: a waived claim bears none, whatever its overdue state. */
  waived: boolean;
  /** Whether the claim is held: a hold leaves it in every total. */
  held?: boolean;
  /** The user a steward assigned the claim's review to; null when never assigned. */
  reviewAssigned?: string | null;
  /** The date the claim was deferred until (YYYY-MM-DD); null if it was never deferred. */
  deferredUntil: string | null;
  /** Whether the claim is deferred now: OPEN, not bound by a statement, and the sheet's today has not yet reached
   *  `deferredUntil` (a bound claim's deferral takes effect only once the binding ends — a claim settled while
   *  bound is then deferred too). A deferred claim counts in no total, is not overdue and cannot be settled. */
  deferred: boolean;
  /** How many proofs the claim carries; one with none cannot be settled or approved while its due is
   *  above the proof threshold in force on its date. */
  proofs: number;
  /** How many of its proofs are receipts (a proof added with no kind chosen is a receipt). */
  proofsReceipt: number;
  /** How many of its proofs are photos. */
  proofsPhoto: number;
  /** The last sheet-today a reminder was written for the claim; null when never reminded. */
  remindedOn?: string | null;
  /** For a claim split off another: the number of the claim it was split from; else null. */
  splitFrom: string | null;
  /** Whether it was added while the period its due-by falls in (its period) was soft-closed. */
  lateEntry: boolean;
  /** The user whose open editor locks the claim for everyone else; null while no editor holds it. */
  lockedBy: string | null;
  /** The user who last edited it (its form or its amount entry); null while never edited. */
  editedBy: string | null;
  /** The number of the bulk settle batch that settled it (or sent it to PENDING); null when none. */
  settleBatch: number | null;
  /** The claim's external reference, unique on the sheet without regard to case; null when none. */
  ref?: string | null;
  /** The claim's tags, sorted and comma and space separated (`a, b`); empty when none. */
  tags?: string;
  /** The reason the claim was voided with, from the sheet's list; null when none was given. */
  voidReason?: string | null;
  /** The claim's comments, oldest first: who wrote each, the sheet's today then (YYYY-MM-DD), and its text. */
  comments?: ClaimComment[];
  /** A DRAFT claim's lines, in the order they were added; with lines, the claim's amount is their total. */
  lines?: ClaimLine[];
  /** The sheet's today when the claim last went to REVIEW (YYYY-MM-DD); null when it never has. */
  reviewOn?: string | null;
  /** The sheet's today when the claim last went to PENDING (YYYY-MM-DD); null when it never has. */
  pendingOn?: string | null;
  /** The claim's shares, in the order given: another person on the sheet holds a percent (two decimals)
   *  of its due. */
  shares?: ClaimShare[];
};

/** One share of a claim: the person holding it and their percent (two decimals). */
export type ClaimShare = { personId: number; share: string };

/** A claim's holders as the screen shows them: `<name> <share>`, comma and space separated. */
export function sharesLine(c: ClaimView, people: { id: number; name: string }[]): string {
  const names = new Map(people.map((p) => [p.id, p.name]));
  return (c.shares ?? []).map((s) => `${names.get(s.personId) ?? ''} ${s.share}`).join(', ');
}

/** Whether a claim is late for review: REVIEW, with a review SLA (whole days; null: none), and its review
 *  day plus the SLA before the sheet's today. */
export function isReviewLate(c: ClaimView, sla: number | null | undefined, today: string | undefined): boolean {
  if (c.status !== 'REVIEW' || sla === null || sla === undefined || !c.reviewOn || !today) return false;
  return addDays(c.reviewOn, sla) < today;
}

/** Whether a PENDING claim is late: with a pending SLA (whole days; null: none), and its pending day
 *  (the sheet's today when it last went to PENDING) plus the SLA before the sheet's today. */
export function isPendingLate(c: ClaimView, sla: number | null | undefined, today: string | undefined): boolean {
  if (c.status !== 'PENDING' || sla === null || sla === undefined || !c.pendingOn || !today) return false;
  return addDays(c.pendingOn, sla) < today;
}

/** One line of a claim: its label, quantity and unit amount (two decimals). */
export type ClaimLine = { label: string; qty: number; unit: string };

/** A claim line as the screen shows it: `<label> <qty> x <unit>`. */
export function lineLine(l: ClaimLine): string {
  return `${l.label} ${l.qty} x ${l.unit}`;
}

export type ClaimComment = { by: string; date: string; text: string };

/** A comment line as the screen shows it: `<user> on <date>: <text>`. */
export function commentLine(c: ClaimComment): string {
  return `${c.by} on ${c.date}: ${c.text}`;
}

export type ClaimLogEntry = { status: ClaimStatus; by: string; date: string; due: string | null };

/** A status log line as the screen shows it: `<STATUS> by <user> on <date> due=<due>`. */
export function logLine(e: ClaimLogEntry): string {
  return `${e.status} by ${e.by} on ${e.date} due=${e.due ?? 'n/a'}`;
}

/** Whether a claim is open: OPEN, or PENDING a steward's approval (handled like an OPEN one). */
export function isOpen(c: ClaimView): boolean {
  return c.status === 'OPEN' || c.status === 'PENDING';
}

/** Whether its statement's figure holds the claim now: stated (a PENDING claim too, like any other that counts). */
export function isBound(c: ClaimView): boolean {
  return c.stated;
}

/**
 * Only open (OPEN or PENDING) and SETTLED claims that are not deferred count toward claimed, due-total and
 * every total (a claim settled while a statement bound it is deferred once the binding ends) — and an open claim only while bound by a statement or its person's retirement date is not reached (`holds`:
 * from `holdsOf`, by person id).
 */
export function counts(c: ClaimView, holds?: Holds): boolean {
  return !c.deferred && (c.status === 'SETTLED' || (isOpen(c) && (isBound(c) || !leftOut(c, holds))));
}

/**
 * The status the claim had at the end of the day `end` (an ISO date), as its status log records it:
 * the status of its last log entry dated on or before it; undefined when it had none yet (added after).
 */
export function statusAsOf(c: ClaimView, end: string): ClaimStatus | undefined {
  let status: ClaimStatus | undefined;
  for (const e of c.log) {
    if (e.date <= end) status = e.status;
  }
  return status;
}

/**
 * Whether the claim counts as of the end of the day `end`: by the status it had then (see statusAsOf) —
 * SETTLED counts, open (OPEN or PENDING) counts — and otherwise as the live rules say (not while deferred
 * now, and one still open now only while bound by a statement or its person is not retired).
 */
export function countsAsOf(c: ClaimView, end: string, holds?: Holds): boolean {
  const status = statusAsOf(c, end);
  if (c.deferred) return false;
  if (status === 'SETTLED') return true;
  if (status !== 'OPEN' && status !== 'PENDING') return false;
  // A retirement leaves out only the claims open now.
  const openNow = c.status === 'OPEN' || c.status === 'PENDING';
  return !c.deferred && (isBound(c) || !openNow || !leftOut(c, holds));
}

/** Whether an open claim is left out: its person's retirement date is reached. A hold (the person's or
 *  the claim's own) leaves nothing out of any total — it only takes the person's pool cuts. */
function leftOut(c: ClaimView, holds?: Holds): boolean {
  return retiredIn(holds?.get(c.personId));
}

export const claimsKey = (sheetId: string) => ['sheet', sheetId, 'claims'] as const;

// Every claim on the sheet, newest first. Keyed under the sheet, so re-loading the sheet re-reads them.
export const claimsQuery = (sheetId: string) =>
  queryOptions({
    queryKey: claimsKey(sheetId),
    queryFn: () => getJson<ClaimView[]>(`/api/sheets/${encodeURIComponent(sheetId)}/claims`),
  });

export function useClaims(sheetId: string) {
  return useQuery(claimsQuery(sheetId));
}

/** Whether the claim counts toward claimed, before the retirement rule: open or SETTLED, and not deferred. */
export function countsClaimed(c: ClaimView): boolean {
  return !c.deferred && (c.status === 'SETTLED' || isOpen(c));
}

/** The sum of the amounts of those of these claims that count toward claimed (open and SETTLED, held
 *  ones included, but the open ones of a person whose retirement date is reached left out unless a
 *  statement binds them), with two decimals; added in whole cents, so the sum is exact. A correction (a
 *  claim that corrects another) is left out. */
export function claimed(claims: ClaimView[], holds?: Holds): string {
  return format(claims
    .filter((c) => countsClaimed(c) && c.corrects == null)
    .filter((c) => c.status === 'SETTLED' || isBound(c) || !retiredIn(holds?.get(c.personId)))
    .reduce((sum, c) => sum + hundredths(c.amount), 0n));
}

export const tagsKey = (sheetId: string) => ['sheet', sheetId, 'tags'] as const;

// Every tag ever used on the sheet, by name. Keyed under the sheet, so re-loading the sheet re-reads them.
export const tagsQuery = (sheetId: string) =>
  queryOptions({
    queryKey: tagsKey(sheetId),
    queryFn: () => getJson<string[]>(`/api/sheets/${encodeURIComponent(sheetId)}/tags`),
  });

export function useTags(sheetId: string) {
  return useQuery(tagsQuery(sheetId));
}

/** The claim's tags, one by one. */
export function tagsOf(c: ClaimView): string[] {
  return (c.tags ?? '').split(',').map((t) => t.trim()).filter((t) => t !== '');
}
