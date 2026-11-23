import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { sheetKey } from '../session/session';

/** A claim's status: DRAFT, then OPEN, then SETTLED; a clerk's settle above the clerk limit leaves
 *  it PENDING until a steward approves (SETTLED) or rejects (OPEN) it. A DRAFT, OPEN or PENDING claim can be VOID; a steward may void a SETTLED one within a week of its settlement.
 *  A DRAFT whose due is above the review threshold goes to REVIEW when opened (counting nowhere) until a steward reviews it (OPEN).
 *  A DRAFT can be DELETED (counting nowhere) and restored to DRAFT on the sheet-today it was deleted. */
export type ClaimStatus = 'DRAFT' | 'OPEN' | 'PENDING' | 'SETTLED' | 'VOID' | 'DELETED' | 'REVIEW';
/** The status changes a person can ask for, as named in the claim's path. */
export type ClaimAction = 'open' | 'review' | 'settle' | 'void' | 'approve' | 'reject' | 'resettle' | 'delete' | 'restore';

export type Claim = {
  id: number;
  personId: number;
  amount: string;
  date: string;
  note: string;
  status: ClaimStatus;
  /** The claim's number as shown, given when it is opened: sheet-wide (1, 2, ...) or within its period (P1-1, X-1); null for a draft. */
  number: string | null;
  /** Who opened the claim; null for a claim never opened. */
  openedBy: string | null;
  /** Whether the claim is bound to its figure by its person's last statement. */
  stated: boolean;
  /** The number of the settled claim this correction (a negative amount) corrects; null otherwise. */
  corrects: string | null;
  /** The claim's status log, oldest first: each status it has had, who gave it, the sheet's today
   *  then, and its due as computed at that moment ("n/a" when unknown). */
  log: ClaimLogLine[];
  /** Whether the claim is deferred on the sheet's today (and not bound by a statement, which holds the deferral off): it counts in no total, is not overdue and cannot be settled. */
  deferred: boolean;
  /** The date the claim was last deferred until (kept once the deferral has passed); null when never deferred. */
  deferredUntil: string | null;
  /** The sheet's today when a reminder was last written for the claim; null when never reminded. */
  remindedOn: string | null;
  /** Whether the claim is in REVIEW and its review day plus the sheet's review SLA is before today. */
  reviewLate: boolean;
  pendingLate: boolean;
  /** The policy version in force on the claim's date: how many policy versions have a from-date on or before it. */
  policy: number;
  /** The user a steward assigned the claim's review to; null when none (kept once reviewed). */
  reviewAssignee: string | null;
  /** Whether a steward waived the claim's late charge: it bears none from then on. */
  waived: boolean;
  /** Whether the claim is held: an open or pending held claim not bound by a statement leaves the live totals. */
  held: boolean;
  /** The number of proofs added to the claim. */
  proofs: number;
  /** The number of receipt proofs added to the claim (a proof added with no kind chosen is a receipt). */
  proofsReceipt: number;
  /** The number of photo proofs added to the claim. */
  proofsPhoto: number;
  /** The number of the claim this one was split off from; null for a claim not made by a split. */
  splitFrom: string | null;
  /** Who holds the claim's editor open (locked against everyone else) on the sheet's today; null when no one does. */
  lockedBy: string | null;
  /** Whether the claim was added while its period was soft-closed. */
  lateEntry: boolean;
  /** The claim's due-by, fixed when it was created; the claim belongs to the period containing it. */
  dueBy: string;
  /** The claim's external reference (spaces around it removed), unique on its sheet regardless of case; null for none. */
  ref: string | null;
  /** The claim's tags: trimmed, lower case, without repeats, sorted. */
  tags: string[];
  /** The reason the claim was voided with, from the sheet's list; null when none was given. */
  voidReason: string | null;
  /** The claim's comments, oldest first: who wrote each, the sheet's today then, and its text. */
  comments: ClaimComment[];
  /** The number of the settle batch (bulk settle) that settled the claim; null for a claim not settled by one. */
  batch: number | null;
  /** The claim's lines, in the order added; a claim with lines has them added up as its amount. */
  lines: ClaimLine[];
  /** The claim's holders, in the order their shares were added: each one's id, name and share (two decimals). */
  shares: ClaimShareHolder[];
};
/** A holder of a share of a claim: another person on the sheet holding a percent of its due. */
export type ClaimShareHolder = { personId: number; name: string; share: string };
/** A line of a DRAFT claim: a label, a whole quantity (at least 1) and a unit amount (two decimals). */
export type ClaimLine = { label: string; qty: number; unit: string };
export type ClaimComment = { by: string; on: string; text: string };
export type ClaimLogLine = { status: ClaimStatus; by: string; on: string; due: string };
export type ClaimSummary = { claimed: Record<string, string>; total: string };

/** Query key for everything about the sheet's claims; under sheetKey, so a re-load re-reads it. */
export const claimsRootKey = (sheet: string) => [...sheetKey(sheet), 'claims'] as const;
export const claimsKey = (sheet: string) => [...claimsRootKey(sheet), 'list'] as const;
export const settleBatchKey = (sheet: string) => [...claimsRootKey(sheet), 'settle-batch'] as const;
export const claimSummaryKey = (sheet: string) => [...claimsRootKey(sheet), 'summary'] as const;

const sheetPath = (sheet: string) => `/api/sheets/${encodeURIComponent(sheet)}`;
export const personClaimsPath = (sheet: string, personId: number) =>
  `${sheetPath(sheet)}/people/${personId}/claims`;

/** The sheet's claims, newest first. */
export function useClaims(sheet: string) {
  return useQuery({
    queryKey: claimsKey(sheet),
    queryFn: () => getJson<Claim[]>(`${sheetPath(sheet)}/claims`),
  });
}

/** The number of the sheet's last settle batch; null when there has been none. */
export function useLastSettleBatch(sheet: string) {
  return useQuery({
    queryKey: settleBatchKey(sheet),
    queryFn: () => getJson<{ batch: number | null }>(`${sheetPath(sheet)}/claims/bulk-settle/batch`),
  });
}

/** Each person's claimed and the sheet's claimed-total, as the store sums them. */
export function useClaimSummary(sheet: string) {
  return useQuery({
    queryKey: claimSummaryKey(sheet),
    queryFn: () => getJson<ClaimSummary>(`${sheetPath(sheet)}/claims/summary`),
  });
}

/** An amount as entered: 0 or more, with up to two decimals. */
export const AMOUNT = /^\d+(\.\d{1,2})?$/;

/** An amount as entered on the claim form: may be negative (a correction), with up to two decimals. */
export const SIGNED_AMOUNT = /^-?\d+(\.\d{1,2})?$/;

/** A claim number as entered: a sheet-wide number (1, 2, ...) or a number within a period (P1-1, X-1). */
export const CLAIM_NUMBER = /^\S{1,120}$/;
