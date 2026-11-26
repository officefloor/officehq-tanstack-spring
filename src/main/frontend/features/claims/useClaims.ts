import { useLiveReads } from '../../api/liveReads';
import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import type { Person } from '../people/usePeople';
import { retiredOn } from '../people/usePeople';

/**
 * Where a claim is in its life: DRAFT -> OPEN -> SETTLED, and DRAFT, OPEN or PENDING -> VOID (and SETTLED -> VOID by a steward within 7 days of settling). A clerk
 * settling above the clerk limit makes it PENDING; a steward approves it (SETTLED) or rejects it (OPEN).
 * Opening one whose due is above the review threshold on its date makes it REVIEW (counting nowhere,
 * voidable); a steward's review makes it OPEN.
 * A DRAFT may be DELETED (counting nowhere), and restored to DRAFT on the sheet-today it was deleted.
 */
export type ClaimStatus = 'DRAFT' | 'OPEN' | 'PENDING' | 'SETTLED' | 'VOID' | 'DELETED' | 'REVIEW';

/** Whether the claim is open: OPEN, or PENDING (handled like OPEN: it counts, goes overdue, bears the late charge). */
export function isOpen(claim: Claim): boolean {
  return claim.status === 'OPEN' || claim.status === 'PENDING';
}

/**
 * Whether the claim's due is held to the figure its person's last statement bound it to: stated
 * (a PENDING claim is bound like any other claim that counts).
 */
export function isBound(claim: Claim): boolean {
  return claim.stated;
}

/**
 * A claim; its amount comes from the server as a two-decimal string ("10.00"). `settledDue` is the
 * due fixed when it was settled (a two-decimal string), or null while its due is live: not yet
 * settled, or settled when the person's grade had no rate.
 */
export type Claim = {
  id: number;
  personId: number;
  amount: string;
  date: string;
  note: string;
  status: ClaimStatus;
  /** Its number once opened: sheet-wide within the fiscal year of its due-by ("FY2026-7"; older ones plain, "7"), or within its period ("P1-2", "X-1" for no period). */
  number: string | null;
  settledDue: string | null;
  /** The user who opened the claim; null while it is a draft. */
  openedBy: string | null;
  /** Whether the person's last statement bound the claim, to `statedDue` (null: it had no figure). */
  stated: boolean;
  statedDue: string | null;
  /** Its external reference (unique on the sheet, without regard to case); null when none. */
  ref: string | null;
  /** Its tags: trimmed, lower-cased, without repeats, sorted; empty when it has none. */
  tags: string[];
  /** The reason it was voided with, from the sheet's void reasons; null when none. */
  voidReason: string | null;
  /** A correction (a negative amount): the number of the SETTLED claim it corrects; null otherwise. */
  corrects: string | null;
  /** The date its rounding follows: its own, or for a correction the date of the claim it corrects. */
  roundsOn: string;
  /** Its due-by (yyyy-mm-dd): fixed when it was created, from the terms in force on the day it was created (the sheet's today then). */
  dueBy: string;
  /** Its status log, oldest first: one line per status it has had, `<STATUS> by <user> on <date> due=<due>`. */
  log: string[];
  /** Its comments, oldest first: one line each, `<user> on <date>: <text>`. */
  comments: string[];
  /** Its lines, in the order added: one each, `<label> <qty> x <unit>`; a claim with lines has their total as its amount. */
  lines: string[];
  /**
   * The number it was added under: larger for a claim added later. A forward-only rate applies only
   * to claims with a number larger than its `forwardAfter` (see `rateForClaim`).
   */
  addedSeq: number | null;
  /** The date it was last deferred until (yyyy-mm-dd); null when never deferred. */
  deferredUntil: string | null;
  /**
   * Whether it was deferred while a statement bound it: the deferral waits for the binding to end,
   * then applies whatever its status (a claim settled while bound stays deferred).
   */
  deferredBound?: boolean;
  /** The last sheet-today on which a reminder was written for it (yyyy-mm-dd); null when never reminded. */
  reminded: string | null;
  /** The sheet's today on which it went to REVIEW (yyyy-mm-dd); null when it never did. */
  reviewDay?: string | null;
  pendingDay?: string | null;
  /** The user a steward assigned its review to (none: never assigned). */
  reviewAssigned?: string | null;
  /** How many proofs the claim carries. */
  proofs: number;
  /** How many of its proofs are of each kind (receipt, photo). */
  proofKinds?: Partial<Record<'receipt' | 'photo', number>>;
  /** The number of the claim it was split off; null unless it was split from another. */
  splitFrom: string | null;
  /** Whether a steward waived its late charge: it bears none from then on. */
  waived?: boolean;
  /** Whether the claim is held: while open and not bound by a statement it counts in no due figure (it stays in claimed). */
  held?: boolean;
  /** Whether it was added while its period was soft-closed. */
  lateEntry: boolean;
  /** The number of the settle batch (bulk settle) that settled it; null when settled one at a time or not settled. */
  settleBatch: number | null;
  /** The user whose open editor locks the claim against everyone else's edits; null when unlocked. */
  lockedBy: string | null;
  /** Who holds a share of it, in the order shared: each a person on the sheet and their share percent ("33.33"). */
  shares?: ClaimShare[];
};

/** One holder of a share of a claim: they take `share` percent of its due, its own person the rest. */
export type ClaimShare = { personId: number; name: string; share: string };

/**
 * Whether the claim is deferred on `today`: a deferred-until date after today and no statement
 * binding it (a bound claim's deferral waits for the binding to end); open, or — deferred while
 * bound — settled. Until then it counts in no total, is not overdue and cannot be settled; from
 * that day on it is an open claim like any other.
 */
export function deferredOn(claim: Claim, today: string | undefined): boolean {
  if (claim.deferredUntil === null || today === undefined || today >= claim.deferredUntil || isBound(claim)) return false;
  return isOpen(claim) || (claim.deferredBound === true && claim.status === 'SETTLED');
}

/** Whether the claim is a correction (a negative amount): its due has no floor and no late charge. */
export function isCorrection(claim: Claim): boolean {
  return claim.amount.trim().startsWith('-');
}

/**
 * Whether the claim keeps a fixed figure, whatever the rates and grades: settled with a figure, or
 * bound by its person's last statement to one.
 */
export function fixedFigure(claim: Claim): string | null {
  if (claim.settledDue !== null) return claim.settledDue;
  return isBound(claim) ? claim.statedDue : null;
}

/**
 * Only OPEN, PENDING and SETTLED claims count toward the due-total and every due figure; a hold (the claim's own
 * or its person's) no longer takes a claim out. An open claim
 * deferred past the sheet's `today`; nor, from the day its person's retirement date is reached
 * (`today` on or after it), does any of their open claims not bound by a statement.
 */
export function counts(claim: Claim, person: Pick<Person, 'holds' | 'retiredFrom'> | undefined, today: string | undefined): boolean {
  // A hold (the claim's own or its person's) no longer takes a claim out of any total.
  return countsInClaimed(claim, person, today);
}

/**
 * Whether the claim counts toward claimed and the claimed-total: as {@link counts}, except that a hold
 * (the claim's own or its person's) does not take it out; only the due figures leave while held.
 */
export function countsInClaimed(claim: Claim, person: Pick<Person, 'retiredFrom'> | undefined, today: string | undefined): boolean {
  if (deferredOn(claim, today)) return false;
  if (claim.status === 'SETTLED') return true;
  if (!isOpen(claim)) return false;
  if (isBound(claim)) return true;
  return person === undefined || !retiredOn(person, today);
}

/** A claim's due-by: fixed when it was created (later changes to the terms or its date leave it). */
export function dueBy(claim: Claim): string {
  return claim.dueBy;
}

/**
 * Whether a claim is overdue: OPEN or PENDING and not deferred, with its due-by plus its grace days
 * (`grace`: its person's grade's, in force on its date) before the sheet's today.
 */
export function overdue(claim: Claim, today: string | undefined, grace?: (claim: Claim) => number): boolean {
  if (!isOpen(claim) || today === undefined || deferredOn(claim, today)) return false;
  const days = grace?.(claim) ?? 0;
  const from = days === 0 ? dueBy(claim)
    : new Date(Date.parse(`${dueBy(claim)}T00:00:00Z`) + days * 86_400_000).toISOString().slice(0, 10);
  return from < today;
}

/** The people by id, to tell which of their OPEN claims count. */
export function peopleById<P extends { id: number }>(people: P[] | undefined): Map<number, P> {
  return new Map((people ?? []).map((p) => [p.id, p]));
}

export const claimsKey = (sheetId: string) => ['sheet', sheetId, 'claims'] as const;
export const tagsKey = (sheetId: string) => ['sheet', sheetId, 'tags'] as const;

/** Every tag ever used on the sheet's claims, in order. */
export function useTags(sheetId: string) {
  return useQuery({
    queryKey: tagsKey(sheetId),
    queryFn: () => getJson<string[]>(`/api/sheets/${encodeURIComponent(sheetId)}/tags`),
  });
}

/** Every claim on the sheet, newest first. */
export function useClaims(sheetId: string) {
  const { live, suffix } = useLiveReads();
  return useQuery({
    queryKey: [...claimsKey(sheetId), ...suffix],
    queryFn: () => getJson<Claim[]>(`/api/sheets/${encodeURIComponent(sheetId)}/claims`, { live }),
  });
}

/** A two-decimal amount in whole cents, so sums are exact (a correction's is negative). */
function cents(amount: string): number {
  const neg = amount.startsWith('-');
  const [whole, frac = ''] = (neg ? amount.slice(1) : amount).split('.');
  const n = Number(whole) * 100 + Number((frac + '00').slice(0, 2));
  return neg ? -n : n;
}

/**
 * The sum of the amounts of the claims that count toward claimed ({@link countsInClaimed}: held ones
 * included, deferred ones not), leaving out corrections, shown with two decimals.
 */
export function claimedTotal(claims: Claim[], people: Map<number, Pick<Person, 'holds' | 'retiredFrom'>>, today: string | undefined): string {
  const total = claims.filter((c) => !isCorrection(c) && countsInClaimed(c, people.get(c.personId), today)).reduce((sum, c) => sum + cents(c.amount), 0);
  const abs = Math.abs(total);
  return `${total < 0 ? '-' : ''}${Math.floor(abs / 100)}.${String(abs % 100).padStart(2, '0')}`;
}

/**
 * Whether a claim is review-late: REVIEW, with its review day plus the sheet's review SLA (days)
 * before the sheet's today. No SLA (null), no review day, or no today: not late.
 */
export function isPendingLate(claim: Claim, sla: number | null | undefined, today: string | undefined): boolean {
  if (claim.status !== 'PENDING' || sla == null || !claim.pendingDay || !today) return false;
  const d = new Date(`${claim.pendingDay}T00:00:00Z`);
  d.setUTCDate(d.getUTCDate() + sla);
  return d.toISOString().slice(0, 10) < today;
}

export function isReviewLate(claim: Claim, sla: number | null | undefined, today: string | undefined): boolean {
  if (claim.status !== 'REVIEW' || sla == null || !claim.reviewDay || !today) return false;
  const d = new Date(`${claim.reviewDay}T00:00:00Z`);
  d.setUTCDate(d.getUTCDate() + sla);
  return d.toISOString().slice(0, 10) < today;
}
