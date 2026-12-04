import { useMutation, useQuery } from '@tanstack/react-query';
import { getJson, postJson, putJson } from '../../api/http';
import { queryClient } from '../../query/queryClient';

/** A claim as the server reports it; `amount` always has two decimals, `date` is yyyy-MM-dd. */
export type ClaimStatus = 'DRAFT' | 'OPEN' | 'PENDING' | 'SETTLED' | 'VOID' | 'DELETED' | 'REVIEW';
export type Claim = { id: number; personId: number; amount: string; date: string; note: string; status: ClaimStatus;
  /** The number given when opened: the sheet's next ("1", "2", ...), or with period numbering
   *  "<period>-<n>" / "X-<n>"; null for a draft (a voided claim keeps the one it had). */
  number: string | null;
  /** The due fixed when the claim was settled (two decimals); null when not settled, or n/a. */
  settledDue: string | null;
  /** The user who opened the claim; null when it was never opened. */
  openedBy: string | null;
  /** Whether the person's last statement bound the claim (it counted then). */
  stated: boolean;
  /** The figure the last statement bound it to (two decimals); null when unbound, or n/a then. */
  statedDue: string | null;
  /** For a correction (a negative amount): the number of the settled claim it corrects; else null. */
  corrects: string | null;
  /** The due-by (yyyy-MM-dd), fixed when the claim was created: its date plus the terms of its
   *  person's grade on that date; later changes to the terms or the claim's date leave it. */
  dueBy: string;
  /** The status log, oldest first: one line per status the claim has had,
   *  "<STATUS> by <user> on <date> due=<due>" (the sheet's today and the due as computed then). */
  log: string[];
  /** Whether the claim is deferred on the sheet's today: deferred until a date after it and not
   *  bound by a statement (a deferral of a bound claim takes effect once the binding ends).
   *  A deferred claim counts in no total, is not overdue and cannot be settled. */
  deferred: boolean;
  /** The date (yyyy-MM-dd) the claim was last deferred until; null when never deferred. */
  deferredUntil: string | null;
  /** The last sheet-today (yyyy-MM-dd) a reminder was written for the claim; null when never reminded. */
  reminded: string | null;
  /** How many proofs the claim has. */
  proofs: number;
  /** How many of its proofs are receipts (a proof added with no kind chosen is a receipt). */
  receiptProofs: number;
  /** How many of its proofs are photos. */
  photoProofs: number;
  /** Whether a steward waived the claim's late charge: it bears none from then on. */
  waived: boolean;
  /** The user a steward assigned the claim's review to; null when never assigned. */
  reviewAssignee: string | null;
  /** Whether the claim is held: while held (and unbound by a statement) an OPEN or PENDING claim
   *  counts in no live total, as a held person's claims do. */
  held: boolean;
  /** The status log as data, oldest first: each status the claim took and the sheet's today (yyyy-mm-dd) then. */
  statuses: { status: ClaimStatus; on: string }[];
  /** For a claim split off another: the number of the claim it was split from; else null. */
  splitFrom: string | null;
  /** The user whose open editor locks the claim for everyone else; null when unlocked. */
  lockedBy: string | null;
  /** Whether the claim was added while its period was soft-closed. */
  lateEntry: boolean;
  /** The claim's external reference; null when none. */
  ref: string | null;
  /** The claim's tags, sorted (trimmed, lower-cased, no repeats); empty when none. */
  tags: string[];
  /** The number of the bulk settle batch that settled it (or made it PENDING); null when none. */
  settleBatch: number | null;
  /** The reason the claim was voided with, from the sheet's list; null when none was given. */
  voidReason: string | null;
  /** The claim's comments, oldest first: "<user> on <date>: <text>" (the sheet's today when written). */
  comments: string[];
  /** The claim's lines, in the order added: "<label> <qty> x <unit>"; with lines, the amount is their sum. */
  lines: string[];
  /** The people holding a share of the claim, in the order added, each with its percent (two decimals). */
  shares: { personId: number; share: string }[] };
export type ClaimAction = 'open' | 'settle' | 'void' | 'approve' | 'review' | 'reject' | 'resettle' | 'delete' | 'restore';
export type ClaimInput = { amount: string; date: string; note: string; corrects: string; ref: string; tags: string };

const sheetPath = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}`;
const claimsKey = (sheetId: string) => ['sheet', sheetId, 'claims'];

/** The query of every claim on the sheet, newest first, under ['sheet', id, 'claims']. */
export const claimsQuery = (sheetId: string) => ({
  queryKey: claimsKey(sheetId),
  queryFn: () => getJson<Claim[]>(`${sheetPath(sheetId)}/claims`),
});

/** Every tag ever used on the sheet's claims, sorted; under the claims key, so every claim change refreshes it. */
export function useSheetTags(sheetId: string) {
  return useQuery({
    queryKey: [...claimsKey(sheetId), 'tags'],
    queryFn: () => getJson<string[]>(`${sheetPath(sheetId)}/tags`),
  });
}

/** Every claim on the sheet, newest first, under ['sheet', id, 'claims']. */
export function useClaims(sheetId: string) {
  return useQuery(claimsQuery(sheetId));
}

/** Add a claim to the person (id null) or save an existing claim. */
export function useSaveClaim(sheetId: string, personId: number) {
  return useMutation({
    mutationFn: ({ id, input }: { id: number | null; input: ClaimInput }) =>
      id === null
        ? postJson<Claim>(`${sheetPath(sheetId)}/people/${personId}/claims`, input)
        : putJson<Claim>(`${sheetPath(sheetId)}/claims/${id}`, input),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
    },
  });
}

/** Change a DRAFT claim's amount from its row, under the claim form's rules: an amount not of
 *  the form's shape (400), a claim that cannot be edited (409), one another user's editor locks
 *  (423), a closed period (409) or a viewer (403) is refused. */
export function useInlineAmount(sheetId: string, claimId: number) {
  return useMutation({
    mutationFn: (amount: string) => putJson<Claim>(`${sheetPath(sheetId)}/claims/${claimId}/amount`, { amount }),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });
}

/** Open a claim's editor: locks the claim for everyone else until the editor is saved or
 *  cancelled, or the sheet's today changes. A claim that cannot be edited (not a draft, or dated
 *  inside a closed period) is refused (409), one another user's editor locks (423), a viewer (403). */
export function useLockClaim(sheetId: string, claimId: number) {
  return useMutation({
    mutationFn: () => postJson<Claim>(`${sheetPath(sheetId)}/claims/${claimId}/lock`, {}),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
    },
  });
}

/** Cancel a claim's editor: releases the signed-in user's lock on it. */
export function useUnlockClaim(sheetId: string) {
  return useMutation({
    mutationFn: (claimId: number) => postJson<Claim>(`${sheetPath(sheetId)}/claims/${claimId}/unlock`, {}),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
    },
  });
}

/** Open, settle, void, approve, review (a steward opens a REVIEW claim), reject or re-settle a claim (only a steward re-settles, and only a
 *  SETTLED claim outside any closed period); a change its status does not allow is refused
 *  (409), and the user who opened a claim settling or approving it, or a clerk approving or
 *  rejecting one, is refused (403); a rejection without a reason, or a void without a reason from the
 *  sheet's list while it has one, is refused (400). A settle may be taken as of a date `on`
 *  (yyyy-mm-dd, on or before the sheet's today): its due is frozen as it stood at the end of that
 *  day; a date after today, or a claim that did not exist then, is refused (409). */
export function useClaimAction(sheetId: string, claimId: number) {
  return useMutation({
    mutationFn: ({ action, reason, on }: { action: ClaimAction; reason?: string; on?: string }) =>
      postJson<Claim>(`${sheetPath(sheetId)}/claims/${claimId}/${action}`,
        action === 'reject' || action === 'void' ? { reason: reason ?? '' }
          : action === 'settle' && on ? { on } : {}),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
    },
  });
}

/** Defer an OPEN claim until a date after the sheet's today; a claim that is not OPEN, one dated
 *  inside a closed period or a date not after today is refused (409), a date that is not a date (400). */
export function useDeferClaim(sheetId: string, claimId: number) {
  return useMutation({
    mutationFn: (until: string) => postJson<Claim>(`${sheetPath(sheetId)}/claims/${claimId}/defer`, { until }),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });
}

/** Remind an OPEN or PENDING claim, once per sheet-today; any other status, or a second
 *  reminder on the same sheet-today, is refused (409). */
export function useRemindClaim(sheetId: string, claimId: number) {
  return useMutation({
    mutationFn: () => postJson<Claim>(`${sheetPath(sheetId)}/claims/${claimId}/remind`, {}),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });
}

/** Hold an OPEN or PENDING claim, or release it when held; any other status is refused (409). */
export function useHoldClaim(sheetId: string, claimId: number) {
  return useMutation({
    mutationFn: () => postJson<Claim>(`${sheetPath(sheetId)}/claims/${claimId}/hold`, {}),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });
}

/** A steward waives an OPEN or PENDING claim's late charge, once; anyone else (403), any other
 *  status, or a claim already waived (409) is refused. */
export function useWaiveClaim(sheetId: string, claimId: number) {
  return useMutation({
    mutationFn: () => postJson<Claim>(`${sheetPath(sheetId)}/claims/${claimId}/waive`, {}),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });
}

/** Comment on a claim; a blank comment is refused (400), as is any change by a viewer, on an
 *  archived sheet or in the as-of view. */
export function useCommentClaim(sheetId: string, claimId: number) {
  return useMutation({
    mutationFn: (text: string) => postJson<Claim>(`${sheetPath(sheetId)}/claims/${claimId}/comments`, { text }),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });
}

/** Share a claim with another person on the sheet, with a percent (two decimals, more than 0.00).
 *  A bad share or no person (400); the claim's own person, one already holding a share, shares
 *  totalling more than 100.00, or a SETTLED, VOID or DELETED claim (409). */
export function useShareClaim(sheetId: string, claimId: number) {
  return useMutation({
    mutationFn: (input: { personId: number | null; share: string }) =>
      postJson<Claim>(`${sheetPath(sheetId)}/claims/${claimId}/shares`, input),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });
}

/** A holder's part of a claim's due in hundredths: the due times their share divided by 100, rounded half to even. */
export function sharePart(due: bigint, share: string): bigint {
  const pct = BigInt(share.replace('.', ''));
  const n = due * pct;
  const d = 10000n;
  const neg = n < 0n;
  const a = neg ? -n : n;
  let q = a / d;
  const r = a % d;
  if (r * 2n > d || (r * 2n === d && q % 2n === 1n)) q += 1n;
  return neg ? -q : q;
}

/** The part of a claim's due (hundredths) its own person keeps: the due less every holder's part. */
export function ownPart(c: Claim, due: bigint): bigint {
  return (c.shares ?? []).reduce((own, s) => own - sharePart(due, s.share), due);
}

/** Add a line (label, quantity, unit amount) to a DRAFT claim: its amount becomes the sum of its lines.
 *  A blank label, a quantity not a whole number of at least 1 or a unit amount not a number with up to
 *  two decimals is refused (400); a claim that is not a DRAFT or dated inside a closed period (409), or
 *  locked by another user's editor (423). */
export function useAddClaimLine(sheetId: string, claimId: number) {
  return useMutation({
    mutationFn: (line: { label: string; qty: string; unit: string }) =>
      postJson<Claim>(`${sheetPath(sheetId)}/claims/${claimId}/lines`, line),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });
}

/** Split an amount off an OPEN claim into a new OPEN claim of the same person (the next number,
 *  opened by the signed-in user). A claim that is not OPEN (or is deferred), one dated inside a closed
 *  period, or an amount not more than 0.00 and less than the claim's is refused (409); a role that
 *  may not open a claim (403); an amount that is not a number with up to two decimals (400). */
export function useSplitClaim(sheetId: string, claimId: number) {
  return useMutation({
    mutationFn: (amount: string) => postJson<Claim>(`${sheetPath(sheetId)}/claims/${claimId}/split`, { amount }),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });
}

/** Part-settle an OPEN claim: the amount is split off and the new claim settled at once (or made
 *  PENDING by the clerk limit); a refusal of either refuses the whole action and changes nothing. */
export function useSettlePart(sheetId: string, claimId: number) {
  return useMutation({
    mutationFn: (amount: string) => postJson<Claim>(`${sheetPath(sheetId)}/claims/${claimId}/settle-part`, { amount }),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });
}

/** A steward assigns a REVIEW claim's review to a user; anyone else (403), a blank user (400) or
 *  another status (409) is refused. */
export function useAssignReview(sheetId: string, claimId: number) {
  return useMutation({
    mutationFn: (user: string) => postJson<Claim>(`${sheetPath(sheetId)}/claims/${claimId}/assign-review`, { user }),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });
}

/** A steward re-dates an OPEN or PENDING claim; anyone else (403), another status or a closed
 *  period old or new (409), a date after the person's retirement (422) or not a date (400) is refused. */
export function useRedateClaim(sheetId: string, claimId: number) {
  return useMutation({
    mutationFn: (date: string) => postJson<Claim>(`${sheetPath(sheetId)}/claims/${claimId}/redate`, { date }),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });
}

/** A steward sets a DRAFT, OPEN or PENDING claim's due-by directly (it then stays as set); anyone
 *  else (403), another status or a closed period old or new (409) or not a date (400) is refused. */
export function useSetDueBy(sheetId: string, claimId: number) {
  return useMutation({
    mutationFn: (date: string) => postJson<Claim>(`${sheetPath(sheetId)}/claims/${claimId}/due-by`, { date }),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });
}

/** The kinds a proof can be: chosen when it is added (receipt when none is chosen). */
export const PROOF_KINDS = ['receipt', 'photo'] as const;
export type ProofKind = (typeof PROOF_KINDS)[number];

/** Raise the claim's proofs count by one, a proof of the kind (none: a receipt); a SETTLED or VOID claim, or one dated inside a closed
 *  period, is refused (409). */
export function useAddProof(sheetId: string, claimId: number) {
  return useMutation({
    mutationFn: (kind: ProofKind | undefined) =>
      postJson<Claim>(`${sheetPath(sheetId)}/claims/${claimId}/proof`, kind ? { kind } : {}),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
    },
  });
}

/** A steward moves a DRAFT, OPEN or PENDING claim to another person on the sheet; anyone else
 *  (403), a settled or voided claim, or one dated inside a closed period (409), or a person retired
 *  on its date (422) is refused. */
export function useReassignClaim(sheetId: string, claimId: number) {
  return useMutation({
    mutationFn: (personId: number) =>
      postJson<Claim>(`${sheetPath(sheetId)}/claims/${claimId}/reassign`, { personId }),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });
}

/** Whether a claim is open in every total: OPEN or PENDING. */
export function isOpen(claim: { status: string }): boolean {
  return claim.status === 'OPEN' || claim.status === 'PENDING';
}

/** Whether a claim counts toward claimed, due-total and every total: only OPEN, PENDING and SETTLED do. */
export function counts(claim: Claim): boolean {
  return isOpen(claim) || claim.status === 'SETTLED';
}

type HoldSpan = { from: string; to: string | null };
/** Each person's holds, by person id. */
export type HeldIds = ReadonlyMap<number, ReadonlyArray<HoldSpan>>;

/** Whether a claim counts toward the live due totals (due-total, the sheet's totals, an open
 *  period's total): it counts, and it is not an OPEN or PENDING claim, unbound by a statement, of a
 *  person whose retirement date is reached on the sheet's today, nor a claim deferred on the sheet's
 *  today; a hold leaves it counting. `heldIds` are from `heldIdsOf`. */
export function countsLive(claim: Claim, heldIds: HeldIds): boolean {
  return counts(claim) && !claim.deferred && !(isOpen(claim) && !claim.stated && isHeldOn(heldIds.get(claim.personId), claim.date));
}

/** Whether a claim counts toward claimed (and the claimed-total): it counts, it is not deferred on
 *  the sheet's today, and it is not an OPEN or PENDING claim, unbound by a statement, of a person
 *  whose retirement date is reached. A hold (the person's or the claim's) leaves it in every total. */
export function countsClaimed(claim: Claim, heldIds: HeldIds): boolean {
  return counts(claim) && !claim.deferred
    && !(isOpen(claim) && !claim.stated && (heldIds.get(claim.personId) ?? []).includes(EVERY_DATE));
}

/** The status the claim had at the end of the day (yyyy-mm-dd), by its status log: that of the last
 *  change made on or before it; null when it was not yet added then (with no log at all: as it is now). */
export function statusAt(claim: Claim, day: string): ClaimStatus | null {
  if (!claim.statuses || claim.statuses.length === 0) return claim.status;
  let at: ClaimStatus | null = null;
  for (const s of claim.statuses) if (s.on <= day) at = s.status;
  return at;
}

/** Whether the claim counts toward a period's total ending on `end`: by the status it had at the end
 *  of that day it counted (OPEN, PENDING or SETTLED); it is not deferred on the sheet's today; and it
 *  was not then, and is not still, an OPEN or PENDING claim, unbound by a statement, of a
 *  person whose retirement date is reached; a hold leaves it counting. */
export function countsAtEnd(claim: Claim, end: string, heldIds: HeldIds): boolean {
  const status = statusAt(claim, end);
  if (status === null) return false;
  const asThen = { status };
  return (isOpen(asThen) || status === 'SETTLED') && !claim.deferred
    && !(isOpen(asThen) && isOpen(claim) && !claim.stated && isHeldOn(heldIds.get(claim.personId), claim.date));
}

/** Whether one of these holds covers the date (yyyy-mm-dd). */
function isHeldOn(holds: ReadonlyArray<HoldSpan> | undefined, date: string): boolean {
  return (holds ?? []).some((h) => h.from <= date && (h.to === null || date <= h.to));
}

/** A span covering every date: a person whose retirement date is reached on the sheet's today has
 *  their unbound OPEN and PENDING claims leave the live totals, whatever their dates, as a hold's would. */
const EVERY_DATE: HoldSpan = { from: '', to: null };

/** The people whose retirement date is reached, by person id, each held on every date: a hold no
 *  longer takes a claim out of any total (it only takes the person's cut in the pools). */
export function heldIdsOf(
  people: ReadonlyArray<{ id: number; holds: HoldSpan[]; retirementReached?: boolean }>,
): Map<number, HoldSpan[]> {
  return new Map(
    people
      .filter((p) => p.retirementReached)
      .map((p) => [p.id, [EVERY_DATE]]),
  );
}

/** An amount as a whole number of cents (amounts always come with two decimals). */
function cents(amount: string): number {
  const negative = amount.trim().startsWith('-');
  const [whole, frac = ''] = amount.trim().replace(/^[-+]/, '').split('.');
  const c = Number(whole || '0') * 100 + Number(frac.padEnd(2, '0').slice(0, 2) || '0');
  return negative ? -c : c;
}

/** Whether the claim corrects another claim. */
export function correctsAnother(claim: Claim): boolean {
  return claim.corrects != null && claim.corrects.trim() !== '';
}

/** The sum of the amounts of these claims that count toward claimed (OPEN and SETTLED, held or not,
 *  less the OPEN claims unbound by a statement of a person whose retirement date is reached), leaving out corrections, with two
 *  decimals; summed in whole cents. */
export function claimed(claims: Claim[], heldIds: HeldIds): string {
  const total = claims.filter((c) => countsClaimed(c, heldIds) && !correctsAnother(c)).reduce((sum, c) => sum + cents(c.amount), 0);
  const abs = Math.abs(total);
  return `${total < 0 ? '-' : ''}${Math.floor(abs / 100)}.${String(abs % 100).padStart(2, '0')}`;
}

/** A claim's due-by: fixed when it was created. */
export function dueBy(claim: Claim): string {
  return claim.dueBy;
}

/** Whether a claim is overdue: it is OPEN or PENDING, not deferred, and its due-by (plus the grace
 *  days of its person's grade on its date: `overdueFrom`, the due-by when not given) is before the sheet's today. */
/** The claim's review day: the sheet's today when it last went to REVIEW; null when it never did. */
export function reviewDay(claim: Claim): string | null {
  let day: string | null = null;
  for (const s of claim.statuses ?? []) if (s.status === 'REVIEW') day = s.on;
  return day;
}

/** Adds whole days to a yyyy-mm-dd date. */
function plusDays(date: string, days: number): string {
  const d = new Date(`${date}T00:00:00Z`);
  d.setUTCDate(d.getUTCDate() + days);
  return d.toISOString().slice(0, 10);
}

/** Whether the claim is review-late: REVIEW, with a review SLA set, and its review day plus the SLA
 *  days before the sheet's today. */
export function isReviewLate(claim: Claim, today: string, reviewSla: number | null | undefined): boolean {
  if (claim.status !== 'REVIEW' || reviewSla == null || today === '') return false;
  const day = reviewDay(claim);
  return day !== null && plusDays(day, reviewSla) < today;
}

/** The claim's pending day: the sheet's today when it last went to PENDING; null when it never did. */
export function pendingDay(claim: Claim): string | null {
  let day: string | null = null;
  for (const s of claim.statuses ?? []) if (s.status === 'PENDING') day = s.on;
  return day;
}

/** Whether the claim is pending-late: PENDING, with a pending SLA set, and its pending day plus the SLA
 *  days before the sheet's today. */
export function isPendingLate(claim: Claim, today: string, pendingSla: number | null | undefined): boolean {
  if (claim.status !== 'PENDING' || pendingSla == null || today === '') return false;
  const day = pendingDay(claim);
  return day !== null && plusDays(day, pendingSla) < today;
}

export function isOverdue(claim: Claim, today: string, overdueFrom: string = dueBy(claim)): boolean {
  return isOpen(claim) && !claim.deferred && today !== '' && overdueFrom < today;
}

export type BulkOpenResult = { opened: number; refused: number };

/** Open the selected claims together, in list order; the server reports how many it opened and
 *  how many it refused (left as they were). */
export function useBulkOpen(sheetId: string) {
  return useMutation({
    mutationFn: (claimIds: number[]) => postJson<BulkOpenResult>(`${sheetPath(sheetId)}/claims/bulk-open`, { claimIds }),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });
}

export type BulkSettleResult = { settled: number; refused: number };

/** Settle the selected claims together, in list order, each by the rules of settling one; the
 *  server reports how many it settled (a clerk's over-limit settle, made PENDING, counts) and how
 *  many it refused (left as they were). */
export function useBulkSettle(sheetId: string) {
  return useMutation({
    mutationFn: (claimIds: number[]) =>
      postJson<BulkSettleResult>(`${sheetPath(sheetId)}/claims/bulk-settle`, { claimIds }),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });
}

export type BulkReassignResult = { reassigned: number; refused: number };

/** Move the selected claims to another person together, in list order, each by the rules of
 *  moving one; the server reports how many it moved and how many it refused (left as they were). */
export function useBulkReassign(sheetId: string) {
  return useMutation({
    mutationFn: ({ claimIds, personId }: { claimIds: number[]; personId: number }) =>
      postJson<BulkReassignResult>(`${sheetPath(sheetId)}/claims/bulk-reassign`, { claimIds, personId }),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });
}

export type BulkRedateResult = { redated: number; refused: number };

/** Re-date the selected claims together, in list order, each by the rules of re-dating one; the
 *  server reports how many it re-dated and how many it refused (left as they were). */
export function useBulkRedate(sheetId: string) {
  return useMutation({
    mutationFn: ({ claimIds, date }: { claimIds: number[]; date: string }) =>
      postJson<BulkRedateResult>(`${sheetPath(sheetId)}/claims/bulk-redate`, { claimIds, date }),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });
}

export type BulkVoidResult = { voided: number; refused: number };

/** Void the selected claims together, in list order, each by the rules of voiding one (with the
 *  reason chosen from the sheet's list); the server reports how many it voided and how many it
 *  refused (left as they were). */
export function useBulkVoid(sheetId: string) {
  return useMutation({
    mutationFn: ({ claimIds, reason }: { claimIds: number[]; reason: string }) =>
      postJson<BulkVoidResult>(`${sheetPath(sheetId)}/claims/bulk-void`, { claimIds, reason }),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });
}
