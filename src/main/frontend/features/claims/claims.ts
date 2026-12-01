import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useSubmitMutation } from '../../api/useSubmitMutation';
import { getJson, postJson, putJson } from '../../api/http';
import { type SheetView, useCurrentUser } from '../session/session';
import { type GradeSpan, gradeOn, type HoldSpan, type Person } from '../people/people';
import { dueOf, fromHundredths, hundredths, NA, type Rate, rateOf } from '../rates/rates';

/** A claim's status: DRAFT -> OPEN -> SETTLED, and DRAFT, OPEN or PENDING -> VOID (a SETTLED one too, by a
 *  steward within 7 days of its settlement, keeping its frozen figure but leaving every total). A clerk's settle of a
 *  claim due above the clerk limit makes it PENDING; a steward approves it (SETTLED) or rejects it (OPEN). */
export type ClaimStatus = 'DRAFT' | 'OPEN' | 'PENDING' | 'SETTLED' | 'VOID' | 'DELETED' | 'REVIEW';
/** A status change a claim's buttons ask for. */
/** 'resettle' freezes a SETTLED claim's due again at today's figure (a steward only). */
export type ClaimAction = 'open' | 'settle' | 'void' | 'approve' | 'reject' | 'resettle'
  /** 'delete' makes a DRAFT DELETED (counting nowhere); 'restore' makes it a DRAFT again, on the sheet-today it was deleted. */
  | 'delete' | 'restore'
  /** 'review' makes a REVIEW claim OPEN, numbered then (a steward only). A claim opened with a due above the
   *  review threshold in force on its date goes to REVIEW: no number, counting in no total, only voidable. */
  | 'review';

/** A claim: its amount with two decimals ("10.00"), its date (YYYY-MM-DD), its note and its status. */
export type Claim = { id: number; personId: number; amount: string; date: string; note: string; status: ClaimStatus;
  /** The order the claim was added in across the store: a forward-only rate applies only to claims
   *  marked above its `forwardAfter`. Absent: every rate applies to it. */
  addedMark?: number | null;
  /** The number given when opened ("12", or by period "P1-3" / "X-2"); null for a draft. */
  number: string | null;
  /** The due fixed when settled (two decimals); null while it is live (not settled, or no rate then). */
  settledDue: string | null;
  /** Who opened the claim; null while a draft. Whoever opened it cannot settle it. */
  openedBy: string | null;
  /** Who last edited the claim; null when never edited. Like its opener, they cannot settle or approve it. */
  editedBy?: string | null;
  /** The bulk-settle batch that settled it (or made it PENDING); null when settled one at a time or not settled. */
  batch?: number | null;
  /** Whether the person's last statement bound this claim: it shows and totals the figure it had then. */
  stated: boolean;
  /** The due the last statement bound, late charge and floor included (two decimals); null when not stated or when it was n/a. */
  statedDue: string | null;
  /** The number of the SETTLED claim of the same person this correction corrects; null when not a correction. */
  corrects: string | null;
  /** The date the claim's live figures round by: its own, or for a correction the date of the claim it corrects. */
  roundsBy: string;
  /** The sheet's rounding mode in force on the date the claim rounds by ('half-up' or 'half-even'); null or
   *  undefined when none is in force then (the policy date decides). */
  rounding?: string | null;
  /** The date the claim is due by (YYYY-MM-DD): fixed when it was created, the terms-th business day after its date (weekends and holidays skipped), by the terms of its
   *  person's grade in force on its date; it does not follow later changes to the terms, the holidays or its date. */
  dueBy: string;
  /** The claim's status log, oldest first: one line per status it has had, as
   *  "<STATUS> by <user> on <date> due=<due>" (the sheet's today then, and its due as computed then). */
  log: string[];
  /** The floor in force on the claim's date (two decimals); null when not given (the sheet's then). */
  floor?: string | null;
  /** The late percent in force on the claim's date (two decimals); null when not given (the sheet's then). */
  latePct?: string | null;
  /** The sheet's late percents (two decimals) by from-date (YYYY-MM-DD), earliest first; before the first, 0.00.
   *  Null when not given (the claim's `latePct`, or the sheet's then, applies at every boundary). */
  lateSteps?: { from: string; pct: string }[] | null;
  /** Whether the claim is deferred on the sheet's today: an OPEN (or VOID) claim whose deferred-until date is after
   *  today. It counts in no total, is not overdue and cannot be settled until today reaches that date. */
  deferred?: boolean;
  /** The date the claim was last deferred until (YYYY-MM-DD), kept once that date has passed; null when never deferred. */
  deferredUntil?: string | null;
  /** How many proofs the claim has. One due above the proof threshold in force on its date is settled or
   *  approved only with at least one. */
  proofs?: number;
  /** How many of the proofs are receipts. */
  proofsReceipt?: number;
  /** How many of the proofs are photos. */
  proofsPhoto?: number;
  /** The number of the claim this one was split off; null when it was not split off another. */
  splitFrom?: string | null;
  /** Who holds the claim's editor open (null when no one): it is locked for everyone else. */
  lockedBy?: string | null;
  /** Whether the claim was added while its period was soft-closed. */
  lateEntry?: boolean;
  /** The last day (the sheet's today then, YYYY-MM-DD) a reminder was written for the claim; null when never. */
  reminded?: string | null;
  /** The sheet's today (YYYY-MM-DD) when the claim last went to REVIEW; null when never. */
  reviewDay?: string | null;
  /** The sheet's today (YYYY-MM-DD) when the claim last went to PENDING; null when never. */
  pendingDay?: string | null;
  /** Whether a steward has waived the claim's late charge: it bears none from then on. */
  waived?: boolean;
  /** The user a steward assigned the claim's review to; null or absent when never assigned. */
  reviewAssigned?: string | null;
  /** Whether the claim is held: while OPEN or PENDING and not bound by a statement, it still counts in every total. */
  held?: boolean;
  /** The grace days in force on the claim's date for its person's grade in force on that date; null or absent when
   *  none. The claim is overdue only once its due-by plus these days is before the sheet's today. */
  grace?: number | null;
  /** The claim's external reference (spaces around it removed); null or absent when none. Unique on the
   *  sheet, compared without regard to case. */
  ref?: string | null;
  /** The claim's tags (trimmed, lower-cased, no repeats), sorted; empty or absent when none. */
  tags?: string[];
  /** The reason it was voided with, from the sheet's list; null or absent when none. */
  voidReason?: string | null;
  /** The claim's comments, oldest first, each as `<user> on <date>: <text>`; empty or absent when none. */
  comments?: string[];
  /** The claim's lines, oldest first, each as `<label> <qty> x <unit>`; empty or absent when none. While it
   *  has lines, its amount is their quantities times unit amounts added up. */
  lines?: string[];
  /** The claim's shares, in the order they were added: each holder (another person on the sheet) and their
   *  percent of the claim's due (two decimals); empty or absent when none. */
  shares?: ClaimShare[] };
/** A share of a claim: the holder, by id and name, and their percent (two decimals) of the claim's due. */
export type ClaimShare = { personId: number; name: string; share: string };
export type ClaimFields = { amount: string; date: string; note: string; corrects?: string; ref?: string; tags?: string };

/** An amount as entered: a number 0.00 or more, with up to two decimals. */
export const AMOUNT = /^\d+(\.\d{1,2})?$/;
/** A claim form's amount: as `AMOUNT`, or negative for a correction. */
export const SIGNED_AMOUNT = /^-?\d+(\.\d{1,2})?$/;
/** A corrected claim's number as entered ("12", "P1-3", "X-2"): no spaces, or blank when not a correction. */
export const CLAIM_NUMBER = /^(\S+)?$/;

/** Whether a claim is a correction: its amount is negative. */
export function isCorrection(c: Claim): boolean {
  return c.amount.trim().startsWith('-');
}
/** A date as entered: YYYY-MM-DD, or blank for the sheet's today. */
export const DATE = /^(\d{4}-\d{2}-\d{2})?$/;

const sheetPath = (sheet: string) => `/api/sheets/${encodeURIComponent(sheet)}`;

/** Every tag ever used on the sheet, sorted. */
export function useTags(sheet: string) {
  return useQuery({
    queryKey: ['claims', sheet, 'tags'],
    queryFn: () => getJson<string[]>(`${sheetPath(sheet)}/tags`),
  });
}

/** A tag's due-total, with two decimals: the dues (as their rows show them now) of the claims carrying it, or
 *  whose person carries it (counted once), that count in a live total, added up; a claim whose figure is n/a adds nothing. */
export function tagDue(tag: string, claims: Claim[], people: Person[], rates: Rate[] | undefined, floor: string,
  late: Late): string {
  let sum = 0n;
  for (const c of live(claims, people, late.today).filter(counts)) {
    const person = people.find((p) => p.id === c.personId);
    if (!(c.tags ?? []).includes(tag) && !(person?.tags ?? []).includes(tag)) continue;
    const d = claimDue(c, rates, person?.grades, floor, late);
    if (d !== undefined) sum += d;
  }
  return fromHundredths(sum);
}

/** Every calendar month (yyyy-mm) any of the sheet's claims is dated in, earliest first. */
export function claimMonths(claims: Claim[]): string[] {
  return [...new Set(claims.map((c) => c.date.slice(0, 7)))].sort();
}

/** A calendar month's due-total (yyyy-mm): the due of the counting claims dated in it, added up per person as their
 *  due-total adds it (not held to the cap) and then over everyone (not trimmed; an n/a figure adds nothing). */
export function monthDue(month: string, claims: Claim[], people: Person[], rates: Rate[] | undefined, floor: string,
  late: Late): string {
  const inMonth = live(claims, people, late.today).filter((c) => c.date.slice(0, 7) === month);
  let sum = 0n;
  for (const p of people) {
    sum += personDue(inMonth.filter((c) => c.personId === p.id), rateOf(rates, p.grade, late.today), rates, p.grades,
      floor, late) ?? 0n;
  }
  return fromHundredths(sum);
}

/** The sheet's claims, newest first. */
export function useClaims(sheet: string) {
  return useQuery({
    queryKey: ['claims', sheet],
    queryFn: () => getJson<Claim[]>(`${sheetPath(sheet)}/claims`),
  });
}

/** Add a claim for a person (no id) or save an existing claim's editor. */
export function useSaveClaim(sheet: string, personId: number) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: ({ id, ...f }: ClaimFields & { id?: number }) =>
      id === undefined
        ? postJson<Claim>(`${sheetPath(sheet)}/people/${personId}/claims`, { user, ...f })
        : putJson<Claim>(`${sheetPath(sheet)}/claims/${id}`, { user, ...f }),
    onSuccess: (_saved, { id }) => {
      // a saved editor releases the claim's lock: close it now, then re-read
      if (id !== undefined) releaseCachedLock(client, sheet, id);
      return client.invalidateQueries({ queryKey: ['claims', sheet] });
    },
  });
}

/** Change a DRAFT claim's amount in its row: saved as the claim form's editor saves it (its date, note
 *  and corrected claim kept), so the server applies the form's rules and writes CLAIM_EDITED. */
export function useInlineAmount(sheet: string, claim: Claim) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: (amount: string) =>
      putJson<Claim>(`${sheetPath(sheet)}/claims/${claim.id}`, {
        user, amount, date: claim.date, note: claim.note ?? '', corrects: claim.corrects ?? '',
        ref: claim.ref ?? '',
      }),
    onSuccess: () => {
      // a save releases the claim's lock, as the editor's save does
      releaseCachedLock(client, sheet, claim.id);
      return client.invalidateQueries({ queryKey: ['claims', sheet] });
    },
  });
}

/** Open (lock) or cancel (unlock) a claim's editor: an open editor locks the claim for every other
 *  user until it is saved or cancelled, or the sheet's today changes. The editor shows for the claim
 *  this user holds the lock on, so `run` marks the cached claim at once (the editor opens or closes on
 *  the press) and the server's answer, re-read after, settles it: a refused lock closes it again. */
export function useClaimEditor(sheet: string, id: number) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  const mutation = useSubmitMutation({
    mutationFn: (step: 'lock' | 'unlock') => postJson<Claim>(`${sheetPath(sheet)}/claims/${id}/${step}`, { user }),
    onSettled: () => client.invalidateQueries({ queryKey: ['claims', sheet] }),
  });
  const { mutate } = mutation;
  const run = (step: 'lock' | 'unlock') => {
    if (mutation.isPending) return;
    const me = user.trim();
    void client.cancelQueries({ queryKey: ['claims', sheet] });
    client.setQueryData<Claim[]>(['claims', sheet], (all) => {
      const target = all?.find((c) => c.id === id);
      if (!all || !target) return all;
      return all.map((c) =>
        c.id === id ? { ...c, lockedBy: step === 'lock' ? me : null }
          // the person has one claim form: opening this editor closes this user's other one
          : step === 'lock' && c.personId === target.personId && c.lockedBy === me ? { ...c, lockedBy: null } : c);
    });
    mutate(step);
  };
  return { ...mutation, run };
}

/** Mark a saved editor's claim as no longer locked, so the editor closes as the save answers. */
export function releaseCachedLock(client: ReturnType<typeof useQueryClient>, sheet: string, id: number) {
  client.setQueryData<Claim[]>(['claims', sheet], (all) => all?.map((c) => (c.id === id ? { ...c, lockedBy: null } : c)));
}

/** Change a claim's status; the server refuses a change its current status does not allow. */
export function useClaimAction(sheet: string, id: number) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: ({ action, reason, on }: { action: ClaimAction; reason?: string; on?: string }) =>
      postJson<Claim>(`${sheetPath(sheet)}/claims/${id}/${action}`,
        on !== undefined ? { user, on } : reason === undefined ? { user } : { user, reason }),
    onSuccess: () => client.invalidateQueries({ queryKey: ['claims', sheet] }),
  });
}

/** Remind an OPEN or PENDING claim, once per sheet-today; the server refuses any other. */
export function useRemindClaim(sheet: string, id: number) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: () => postJson<Claim>(`${sheetPath(sheet)}/claims/${id}/remind`, { user }),
    onSuccess: () => client.invalidateQueries({ queryKey: ['claims', sheet] }),
  });
}

/** Comment a claim; the server refuses an empty comment. */
export function useCommentClaim(sheet: string, id: number) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: (text: string) => postJson<Claim>(`${sheetPath(sheet)}/claims/${id}/comment`, { user, text }),
    onSuccess: () => client.invalidateQueries({ queryKey: ['claims', sheet] }),
  });
}

/** A line added to a claim: a label, a quantity (a whole number, at least 1) and a unit amount. */
export type ClaimLineFields = { label: string; qty: string; unit: string };

/** Add a line to a DRAFT claim; the server refuses any other, one in a closed period or one another user holds open. */
export function useAddClaimLine(sheet: string, id: number) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: (line: ClaimLineFields) => postJson<Claim>(`${sheetPath(sheet)}/claims/${id}/lines`, { user, ...line }),
    onSuccess: () => client.invalidateQueries({ queryKey: ['claims', sheet] }),
  });
}

/** Defer an OPEN claim until a date after the sheet's today; the server refuses any other. */
export function useDeferClaim(sheet: string, id: number) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: (until: string) => postJson<Claim>(`${sheetPath(sheet)}/claims/${id}/defer`, { user, until }),
    onSuccess: () => client.invalidateQueries({ queryKey: ['claims', sheet] }),
  });
}

/** Re-date an OPEN or PENDING claim (a steward only); the server refuses a date after the person's retirement
 *  or a claim, or new date, inside a closed period. */
export function useRedateClaim(sheet: string, id: number) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: (date: string) => postJson<Claim>(`${sheetPath(sheet)}/claims/${id}/redate`, { user, date }),
    onSuccess: () => client.invalidateQueries({ queryKey: ['claims', sheet] }),
  });
}

/** Set a DRAFT, OPEN or PENDING claim's due-by directly (a steward only); it stays as set, and the claim's
 *  overdue state, late charge, grace and period follow it. The server refuses a claim, or new due-by,
 *  inside a closed period. */
export function useSetDueBy(sheet: string, id: number) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: (date: string) => postJson<Claim>(`${sheetPath(sheet)}/claims/${id}/due-by`, { user, date }),
    onSuccess: () => client.invalidateQueries({ queryKey: ['claims', sheet] }),
  });
}

/** Waive an OPEN or PENDING claim's late charge (a steward only, once); the server refuses any other. */
export function useWaiveClaim(sheet: string, id: number) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: () => postJson<Claim>(`${sheetPath(sheet)}/claims/${id}/waive`, { user }),
    onSuccess: () => client.invalidateQueries({ queryKey: ['claims', sheet] }),
  });
}

/** Assign a REVIEW claim's review to a user (a steward only); the server refuses a blank user or any other status. */
export function useAssignReview(sheet: string, id: number) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: (assignee: string) => postJson<Claim>(`${sheetPath(sheet)}/claims/${id}/assign-review`, { user, assignee }),
    onSuccess: () => client.invalidateQueries({ queryKey: ['claims', sheet] }),
  });
}

/** Hold an OPEN or PENDING claim, or release it when held; the server refuses any other status. */
export function useHoldClaim(sheet: string, id: number) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: () => postJson<Claim>(`${sheetPath(sheet)}/claims/${id}/hold`, { user }),
    onSuccess: () => client.invalidateQueries({ queryKey: ['claims', sheet] }),
  });
}

/** The kinds a proof may be. */
export const PROOF_KINDS = ['receipt', 'photo'] as const;
export type ProofKind = (typeof PROOF_KINDS)[number];

/** Raise a claim's proofs count by one, a proof of the kind chosen ('' when none is chosen: a receipt);
 *  the server refuses a SETTLED or VOID claim, or one in a closed period. */
export function useAddProof(sheet: string, id: number) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: (kind: ProofKind | '') =>
      postJson<Claim>(`${sheetPath(sheet)}/claims/${id}/proof`, kind ? { user, kind } : { user }),
    onSuccess: () => client.invalidateQueries({ queryKey: ['claims', sheet] }),
  });
}

/** Split an OPEN claim: the amount (more than 0.00, less than the claim's) goes to a new OPEN claim. */
export function useSplitClaim(sheet: string, id: number) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: (amount: string) => postJson<Claim>(`${sheetPath(sheet)}/claims/${id}/split`, { user, amount }),
    onSuccess: () => client.invalidateQueries({ queryKey: ['claims', sheet] }),
  });
}

/** Part-settle an OPEN claim: the amount is split off and the new claim settled at once (or PENDING). */
export function useSettlePart(sheet: string, id: number) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: (amount: string) => postJson<Claim>(`${sheetPath(sheet)}/claims/${id}/settle-part`, { user, amount }),
    onSuccess: () => client.invalidateQueries({ queryKey: ['claims', sheet] }),
  });
}

/** Share a claim with another person on the sheet: they hold a percent (two decimals, more than 0.00) of its due.
 *  The server refuses the claim's own person, a person already holding a share, shares totalling more than 100.00,
 *  and a SETTLED, VOID or DELETED claim. */
export function useShareClaim(sheet: string, id: number) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: ({ personId, share }: { personId: number; share: string }) =>
      postJson<Claim>(`${sheetPath(sheet)}/claims/${id}/share`, { user, personId, share }),
    onSuccess: () => client.invalidateQueries({ queryKey: ['claims', sheet] }),
  });
}

/** Move a claim to another person on the sheet (a steward only; a SETTLED or VOID claim cannot move). */
export function useReassignClaim(sheet: string, id: number) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: (personId: number) => postJson<Claim>(`${sheetPath(sheet)}/claims/${id}/reassign`, { user, personId }),
    onSuccess: () => client.invalidateQueries({ queryKey: ['claims', sheet] }),
  });
}

/** Whether a claim counts toward claimed, due-total and every total: only OPEN, PENDING and SETTLED ones do. */
export function counts(claim: Claim): boolean {
  return claim.status === 'OPEN' || claim.status === 'PENDING' || claim.status === 'SETTLED';
}

/** The status a claim had at the end of `day` (YYYY-MM-DD), as its status log records it: the status of
 *  its last line made on or before that day; null when it was added after. A claim with no log at all
 *  (made before the log was kept) has its status now. */
export function statusAt(claim: Claim, day: string): ClaimStatus | null {
  const log = claim.log ?? [];
  if (log.length === 0) return claim.status;
  let status: ClaimStatus | null = null;
  for (const line of log) {
    const m = /^(\w+) by .* on (\d{4}-\d{2}-\d{2}) due=\S*$/.exec(line);
    if (m && m[2] <= day) status = m[1] as ClaimStatus;
  }
  return status;
}

/** Whether a claim is still to be paid (OPEN or PENDING): it goes overdue, bears the late charge and a hold
 *  takes it out of the totals. */
export function outstanding(claim: Claim): boolean {
  return claim.status === 'OPEN' || claim.status === 'PENDING';
}

/** Whether a claim shows and totals the figure its person's last statement bound: a stated claim does, PENDING
 *  included, like any other claim that counts. */
export function bound(claim: Claim): boolean {
  return claim.stated;
}

/** The people fields `live` reads: each person's holds and retirement date. */
export type LivePerson = { id: number; holds: HoldSpan[]; retiredFrom?: string | null };

/** The claims that may count in a live total (a person's, the sheet's or a period's): all but the deferred
 *  claims and the OPEN and PENDING claims, not bound by a statement, of a person whose retirement date the sheet's `today` (YYYY-MM-DD) has reached. A hold (the claim's or its person's) takes
 *  no claim out of any total; it only takes a held person's cut out of the pools. Whether each counts at all is
 *  still up to `counts`. */
export function live(claims: Claim[], people: LivePerson[] | undefined, today: string): Claim[] {
  const byId = new Map((people ?? []).map((p) => [p.id, p]));
  return claims.filter((c) => {
    if (c.deferred) return false;
    if (!outstanding(c) || bound(c)) return true;
    const p = byId.get(c.personId);
    return !(p?.retiredFrom && today && p.retiredFrom <= today);
  });
}

/** The claims that may count toward claimed (a person's and the sheet's claimed-total): as `live`. */
export function claimable(claims: Claim[], people: LivePerson[] | undefined, today: string): Claim[] {
  const byId = new Map((people ?? []).map((p) => [p.id, p]));
  return claims.filter((c) => {
    if (c.deferred) return false;
    if (!outstanding(c) || bound(c)) return true;
    const p = byId.get(c.personId);
    return !(p?.retiredFrom && today && p.retiredFrom <= today);
  });
}

/** Whether a person is active on the sheet's `today` (YYYY-MM-DD): they have an OPEN or PENDING claim that
 *  counts in a live total (see `live`) dated within the 30 days up to and including today. */
export function isActive(personId: number, claims: Claim[], people: LivePerson[] | undefined,
    today: string): boolean {
  if (!today) return false;
  const from = plusDays(today, -29);
  return live(claims.filter((c) => c.personId === personId), people, today)
    .some((c) => outstanding(c) && c.date >= from && c.date <= today);
}

/** The sum of the counting (OPEN, PENDING and SETTLED) claims' amounts, leaving out corrections (claims that
 *  correct another), with two decimals. */
export function claimed(claims: Claim[]): string {
  return fromHundredths(claims.filter((c) => counts(c) && !c.corrects).reduce((sum, c) => sum + hundredths(c.amount), 0n));
}

/** What a late charge needs: the sheet's terms, its today and its late percent (each undefined or
 *  '' while not known: no charge). */
export type Late = { terms: string | undefined; today: string; pct: string | undefined;
  /** The sheet's policy date as set ('' or undefined when blank: the sheet's today is in force). */
  policy?: string;
  /** The sheet's cap (two decimals; '', null or undefined when blank: none): the most a person's due-total may be. */
  cap?: string | null;
  /** The cap's history, earliest from-date first (each value two decimals; null when blank: none); when
   *  known, a person's cap is the one in force on the date of their latest claim that counts. */
  caps?: CapStep[];
  /** Each person's cut total (in hundredths) by person id: the cap covers a person's due-total plus their
   *  cut total (none when not known: 0). */
  cuts?: Map<number, bigint> };

/** A value of the cap from a date (YYYY-MM-DD) on: in force until the next one's from-date. */
export type CapStep = { from: string; value: string | null };

/** The cap in force on a date (two decimals; null or undefined when none): from the cap's history when
 *  known (none before its first from-date), else the sheet's cap. */
export function capOn(late: Late, date: string): string | null | undefined {
  if (!late.caps) return late.cap;
  let value: string | null = null;
  for (const step of late.caps) {
    if (step.from <= date) value = step.value;
  }
  return value;
}

/** A person's cap: the one in force on the date of their latest claim that counts in a live total among
 *  `claims` (the sheet's today when none does). */
export function personCap(personId: number, claims: Claim[], people: LivePerson[] | undefined, late: Late): string | null | undefined {
  const date = live(claims.filter((c) => c.personId === personId && counts(c)), people, late.today)
    .reduce((latest, c) => (c.date > latest ? c.date : latest), '');
  return capOn(late, date || late.today);
}

/** A person's due-total (in hundredths; undefined is n/a) held to the sheet's cap less their cut total (in
 *  hundredths; not below 0): the cap covers the due-total plus the cut total. A due-total of n/a is not capped. */
export function capped(due: bigint | undefined, cap: string | null | undefined, cut: bigint = 0n): bigint | undefined {
  if (due === undefined || cap === undefined || cap === null || cap.trim() === '') return due;
  let max = hundredths(cap) - cut;
  if (max < 0n) max = 0n;
  return due > max ? max : due;
}

/** How far a person's due-total (in hundredths; undefined is n/a) is above the sheet's cap less their cut total (see
 *  `capped`): 0 when it is not, when no cap is set or when it is n/a. */
export function excess(due: bigint | undefined, cap: string | null | undefined, cut: bigint = 0n): bigint {
  const held = capped(due, cap, cut);
  return due === undefined || held === undefined ? 0n : due - held;
}

/** Whether a claim's live figures round half up: by the rounding mode in force on the date it rounds by
 *  when one is; else it rounds by a date before the policy date in force
 *  (the sheet's today when the policy date is blank); else half to even. */
export function roundsHalfUp(c: Claim, late: Late): boolean {
  if (c.rounding) return c.rounding === 'half-up';
  const policy = late.policy || late.today;
  return policy !== '' && (c.roundsBy ?? c.date) < policy;
}

/** The late percent in force on a date from the claim's late steps; the claim's `latePct` (or the sheet's) when it has
 *  no steps. */
function latePctOn(c: Claim, date: string, late: Late): string | undefined {
  if (!c.lateSteps) return c.latePct ?? late.pct;
  let pct = '0.00';
  for (const s of c.lateSteps) if (s.from <= date) pct = s.pct;
  return pct;
}

/** The date `days` after a YYYY-MM-DD date, as YYYY-MM-DD. */
function plusDays(date: string, days: number): string {
  return new Date(Date.parse(date) + days * 86_400_000).toISOString().slice(0, 10);
}

/** The late charge (in hundredths) on a claim's figure (in hundredths): for every full 30 days the claim is overdue
 *  on the sheet's today, the late percent in force on that boundary date (its due-by plus its grace, plus 30, 60, 90 ... days) of
 *  the figure plus the charges of the boundaries before it (compounding), rounded like its due, added up (a boundary at 0.00 adds nothing). Never bound by a
 *  statement: it follows the sheet's today. 0 when the claim is not overdue, is a correction or has its late charge waived. */
export function lateCharge(c: Claim, figure: bigint, late: Late): bigint {
  if (late.pct === undefined || isCorrection(c) || c.waived || !overdue(c, late.terms, late.today)) return 0n;
  const due = overdueFrom(c, late.terms);
  const days = Math.round((Date.parse(late.today) - Date.parse(due)) / 86_400_000);
  const periods = Math.floor(days / 30);
  let sum = 0n;
  for (let i = 1; i <= periods; i++) {
    const pct = latePctOn(c, plusDays(due, 30 * i), late);
    if (pct === undefined || hundredths(pct) === 0n) continue;
    sum += dueOf(figure + sum, pct, roundsHalfUp(c, late));
  }
  return sum;
}

/** A claim's due in hundredths: fixed once settled (its late charge frozen in), else the due its person's last
 *  statement bound when stated (as shown then, late charge and floor included), else its live figure held to the
 *  floor in force on its date, plus the late charge worked out on that floored figure — live at the grade's rate in force on its date (the
 *  person's grade in force on that date), the rate figure alone. A correction has no floor (nor late charge). Undefined (n/a) when that figure is n/a. */
export function claimDue(c: Claim, rates: Rate[] | undefined, grades: GradeSpan[] | undefined, floor: string | undefined,
  late: Late): bigint | undefined {
  if (c.settledDue !== null) return hundredths(c.settledDue);
  // bound by a statement: the due as shown then, late charge and floor included
  if (bound(c)) return c.statedDue === null ? undefined : hundredths(c.statedDue);
  const rate = rateOf(rates, gradeOn(grades, c.date), c.date, false, c.addedMark);
  if (rate === undefined) return undefined;
  const base = dueOf(hundredths(c.amount), rate, roundsHalfUp(c, late));
  if (isCorrection(c)) return base + lateCharge(c, base, late);
  // the floor is applied first; the late charge is worked out on the floored figure
  const f = c.floor ?? floor;
  const min = f === undefined || f === null ? 0n : hundredths(f);
  const held = base < min ? min : base;
  return held + lateCharge(c, held, late);
}

/** The due a claim shows (see `claimDue`), with two decimals; n/a when its figure is. */
export function figure(c: Claim, rates: Rate[] | undefined, grades: GradeSpan[] | undefined, floor: string | undefined,
  late: Late): string {
  const d = claimDue(c, rates, grades, floor, late);
  return d === undefined ? NA : fromHundredths(d);
}

/** A claim's due-by (YYYY-MM-DD), fixed when it was created; '' while the terms are not known. */
export function dueBy(c: Claim, terms: string | undefined): string {
  return terms === undefined ? '' : c.dueBy ?? '';
}

/** The date a claim's overdue time counts from (YYYY-MM-DD): its due-by plus its grace days, when any; '' while the
 *  terms are not known. */
export function overdueFrom(c: Claim, terms: string | undefined): string {
  const due = dueBy(c, terms);
  return due !== '' && c.grace ? plusDays(due, c.grace) : due;
}

/** Whether a claim is review-late: it is REVIEW and its review day plus the sheet's review SLA in
 *  days (blank: none, never late) is before the sheet's today. */
export function reviewLate(c: Claim, sla: string | undefined, today: string): boolean {
  return c.status === 'REVIEW' && c.reviewDay != null && sla !== undefined && sla.trim() !== '' && today !== ''
    && plusDays(c.reviewDay, Number(sla)) < today;
}

/** Whether a claim is pending-late: it is PENDING and its pending day plus the sheet's pending SLA in
 *  days (blank: none, never late) is before the sheet's today. */
export function pendingLate(c: Claim, sla: string | undefined, today: string): boolean {
  return c.status === 'PENDING' && c.pendingDay != null && sla !== undefined && sla.trim() !== '' && today !== ''
    && plusDays(c.pendingDay, Number(sla)) < today;
}

/** Whether a claim is overdue: it is OPEN or PENDING, not deferred, and its due-by plus its grace is before the sheet's
 *  today. */
export function overdue(c: Claim, terms: string | undefined, today: string): boolean {
  return outstanding(c) && !c.deferred && terms !== undefined && today !== '' && overdueFrom(c, terms) < today;
}

/** A person's due-total, in hundredths: the sum of the dues of their counting claims as their rows
 *  show them (rounded per claim) — a settled claim's frozen due, else the claim's figure (a stated
 *  claim's bound one, else its live one at the grade's rate in force on its date) plus its late
 *  charge, held to at least the floor in force on its date; a live claim with no rate on its date adds nothing, nor does
 *  one whose grade (the person's grade in force on its date) has no rate on the sheet's today (a rate
 *  that has ended by today still lets its claims count).
 *  Undefined (n/a) when the grade in force today has no rate on the sheet's today (`pct`), no live
 *  claim counts and no settled or stated claim keeps a figure. */
export function personDue(mine: Claim[], pct: string | undefined, rates: Rate[] | undefined, grades: GradeSpan[] | undefined,
  floor: string | undefined, late: Late): bigint | undefined {
  let sum = 0n;
  let any = pct !== undefined;
  for (const c of mine.filter(counts)) {
    const fixed = c.settledDue !== null || (bound(c) && c.statedDue !== null);
    if (fixed) {
      sum += claimDue(c, rates, grades, floor, late) ?? 0n;
      any = true;
    } else if (!bound(c) && rateOf(rates, gradeOn(grades, c.date), late.today, true, c.addedMark) !== undefined) {
      // a live claim counts when the grade it is claimed under has a rate on the sheet's today (or
      // one that has since ended); one dated after its rate's end has no figure and is skipped
      const d = claimDue(c, rates, grades, floor, late);
      if (d !== undefined || rateOf(rates, gradeOn(grades, c.date), late.today, false, c.addedMark) !== undefined) any = true;
      sum += d ?? 0n;
    }
  }
  return any ? sum : undefined;
}

/** The figure a counting claim adds to its own person's due-total (see `personDue`), in hundredths; undefined when
 *  it adds none. `grades` are its own person's. */
function countedDue(c: Claim, rates: Rate[] | undefined, grades: GradeSpan[] | undefined, floor: string | undefined,
  late: Late): bigint | undefined {
  if (!counts(c)) return undefined;
  if (c.settledDue !== null || (bound(c) && c.statedDue !== null)) return claimDue(c, rates, grades, floor, late);
  if (!bound(c) && rateOf(rates, gradeOn(grades, c.date), late.today, true, c.addedMark) !== undefined) {
    return claimDue(c, rates, grades, floor, late);
  }
  return undefined;
}

/** A holder's part of a claim's due (both in hundredths): the due times the share divided by 100, rounded half to even. */
export function partOf(due: bigint, share: string): bigint {
  const n = due * hundredths(share);
  const d = 10000n;
  let q = n / d;
  const r = n - q * d;
  const twice = 2n * (r < 0n ? -r : r);
  if (twice > d || (twice === d && q % 2n !== 0n)) q += n < 0n ? -1n : 1n;
  return q;
}

/** A holder's part of a live claim (in hundredths, from the amount in hundredths): the amount times the share divided
 *  by 100, times the rate of the holder's grade divided by 100, rounded to two decimals as the claim rounds. */
export function partAt(amount: bigint, share: string, pct: string, halfUp: boolean): bigint {
  if (amount < 0n) return -partAt(-amount, share, pct, halfUp);
  const exact = amount * hundredths(share) * hundredths(pct);
  const d = 100000000n;
  const q = exact / d;
  const r = exact % d;
  return 2n * r > d || (2n * r === d && (halfUp || q % 2n === 1n)) ? q + 1n : q;
}

/** A person's share parts (in hundredths) over the counting claims of `liveClaims` (the sheet's claims that may count
 *  live) that `which` takes: `given` is the holders' parts of the person's own claims, `held` the person's parts of
 *  others' claims, and `holds` whether they hold any part at all. A holder's part is the claim's amount times their
 *  share / 100 times the rate of their own grade in force on the claim's date / 100, rounded like the claim (0.00, and
 *  not held, when that grade has no rate); a settled claim keeps its frozen parts (its frozen due times the share / 100).
 *  A claim whose due is n/a has no parts. */
export function shareParts(personId: number, liveClaims: Claim[], people: Person[] | undefined, rates: Rate[] | undefined,
  floor: string | undefined, late: Late, which: (c: Claim) => boolean = () => true): { given: bigint; held: bigint; holds: boolean } {
  const parts = { given: 0n, held: 0n, holds: false };
  for (const c of liveClaims) {
    const shares = c.shares ?? [];
    if (shares.length === 0 || !which(c)) continue;
    if (c.personId !== personId && !shares.some((s) => s.personId === personId)) continue;
    const owner = people?.find((p) => p.id === c.personId);
    if (!owner) continue;
    const due = countedDue(c, rates, owner.grades, floor, late);
    if (due === undefined) continue;
    for (const s of shares) {
      const holder = people?.find((p) => p.id === s.personId);
      if (!holder) continue;
      let part: bigint;
      if (c.settledDue !== null) {
        // a settled claim keeps its parts frozen: its frozen due times the share divided by 100
        part = partOf(due, s.share);
      } else {
        const pct = rateOf(rates, gradeOn(holder.grades, c.date), c.date, false, c.addedMark);
        // the holder's grade has no rate on the claim's date: their part is 0.00 (an n/a total stays n/a)
        if (pct === undefined) continue;
        part = partAt(hundredths(c.amount), s.share, pct, roundsHalfUp(c, late));
      }
      if (c.personId === personId) parts.given += part;
      if (s.personId === personId) {
        parts.held += part;
        parts.holds = true;
      }
    }
  }
  return parts;
}

/** A figure of a person's own claims (in hundredths; undefined is n/a) with their share parts: less the parts they gave,
 *  plus the parts they hold (a held part makes an n/a figure a number). */
export function withParts(own: bigint | undefined, parts: { given: bigint; held: bigint; holds: boolean }): bigint | undefined {
  if (own === undefined) return parts.holds ? parts.held : undefined;
  return own - parts.given + parts.held;
}

/** A person's due-total as their row shows it, held to their cap (see `personCap`) less their cut total (in hundredths; undefined is n/a), from all the sheet's claims. */
export function personDueOf(p: Person, claims: Claim[], people: Person[], rates: Rate[] | undefined, floor: string | undefined,
  late: Late): bigint | undefined {
  return capped(uncappedDueOf(p, claims, people, rates, floor, late), personCap(p.id, claims, people, late),
    late.cuts?.get(p.id) ?? 0n);
}

/** A person's due-total before the sheet's cap (in hundredths; undefined is n/a), from all the sheet's claims. */
export function uncappedDueOf(p: Person, claims: Claim[], people: Person[], rates: Rate[] | undefined, floor: string | undefined,
  late: Late): bigint | undefined {
  const counted = live(claims, people, late.today);
  return withParts(personDue(counted.filter((c) => c.personId === p.id), rateOf(rates, p.grade, late.today), rates,
    p.grades, floor, late), shareParts(p.id, counted, people, rates, floor, late));
}

/** How many of the selected claims a bulk open opened and how many it refused. */
export type BulkOpenResult = { opened: number; refused: number };

/** Open the selected claims together: the server opens each that can be, in list order. */
export function useBulkOpen(sheet: string) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: (ids: number[]) => postJson<BulkOpenResult>(`${sheetPath(sheet)}/claims/bulk-open`, { user, ids }),
    onSettled: () => client.invalidateQueries({ queryKey: ['claims', sheet] }),
  });
}

/** How many of the selected claims a bulk settle settled (PENDING counts) and how many it refused. */
export type BulkSettleResult = { settled: number; refused: number;
  /** The number of the batch it made; null when it settled none. */
  batch: number | null };

/** Settle the selected claims together: the server settles each that can be, in list order. */
export function useBulkSettle(sheet: string) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: (ids: number[]) => postJson<BulkSettleResult>(`${sheetPath(sheet)}/claims/bulk-settle`, { user, ids }),
    onSuccess: (result) => {
      if (result.batch != null) {
        // the sheet's last batch is now this one (re-loading the sheet would re-read everything)
        client.setQueryData<SheetView>(['sheet', sheet], (view) => (view ? { ...view, lastBatch: result.batch } : view));
      }
    },
    onSettled: () => client.invalidateQueries({ queryKey: ['claims', sheet] }),
  });
}

/** How many of the selected claims a bulk move moved and how many it refused. */
export type BulkReassignResult = { reassigned: number; refused: number };

/** Move the selected claims together to one person: the server moves each that can be, in list order. */
export function useBulkReassign(sheet: string) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: ({ ids, personId }: { ids: number[]; personId: number }) =>
      postJson<BulkReassignResult>(`${sheetPath(sheet)}/claims/bulk-reassign`, { user, ids, personId }),
    onSettled: () => client.invalidateQueries({ queryKey: ['claims', sheet] }),
  });
}

/** How many of the selected claims a bulk re-date re-dated and how many it refused. */
export type BulkRedateResult = { redated: number; refused: number };

/** Re-date the selected claims together: the server re-dates each that can be, in list order. */
export function useBulkRedate(sheet: string) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: ({ ids, date }: { ids: number[]; date: string }) =>
      postJson<BulkRedateResult>(`${sheetPath(sheet)}/claims/bulk-redate`, { user, ids, date }),
    onSettled: () => client.invalidateQueries({ queryKey: ['claims', sheet] }),
  });
}

/** How many of the selected claims a bulk void voided and how many it refused. */
export type BulkVoidResult = { voided: number; refused: number };

/** Void the selected claims together, with a reason from the sheet's list ('' for none): the server
 *  voids each that can be, in list order. */
export function useBulkVoid(sheet: string) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: ({ ids, reason }: { ids: number[]; reason: string }) =>
      postJson<BulkVoidResult>(`${sheetPath(sheet)}/claims/bulk-void`, { user, ids, reason }),
    onSettled: () => client.invalidateQueries({ queryKey: ['claims', sheet] }),
  });
}

/** A person's overdue figures: how many of their counting claims are overdue, and those claims' due
 *  added up (in hundredths) as their due-total adds it; `mine` are the claims that may count live. */
export function overdueFigures(mine: Claim[], lateOn: Late, pct: string | undefined,
  rates: Rate[] | undefined, grades: GradeSpan[] | undefined, floor: string | undefined): { count: number; total: bigint } {
  const late = mine.filter(counts).filter((c) => overdue(c, lateOn.terms, lateOn.today));
  return { count: late.length, total: personDue(late, pct, rates, grades, floor, lateOn) ?? 0n };
}

/** The sheet's due-total: each person's due-total added up, skipping anyone whose due-total is n/a. */
export function dueTotal(claims: Claim[], people: Person[], rates: Rate[] | undefined, today: string, floor: string,
  lateOn: Late): string {
  const figures: bigint[] = [];
  for (const p of people) {
    const due = personDueOf(p, claims, people, rates, floor, { ...lateOn, today });
    if (due !== undefined) figures.push(due);
  }
  return fromHundredths(trimmedSum(figures));
}

/** People's figures added up, leaving out the single highest and the single lowest when there are
 *  three or more of them (the sheet's due-total and overdue-total are trimmed this way). */
export function trimmedSum(figures: bigint[]): bigint {
  let sum = 0n;
  for (const f of figures) sum += f;
  if (figures.length < 3) return sum;
  let lo = figures[0];
  let hi = figures[0];
  for (const f of figures) {
    if (f < lo) lo = f;
    if (f > hi) hi = f;
  }
  return sum - lo - hi;
}

/** The sheet's overdue figures: each person's overdue count and overdue-total added up. */
export function overdueTotals(claims: Claim[], people: Person[], rates: Rate[] | undefined, today: string, floor: string,
  lateOn: Late): { count: number; total: bigint } {
  let count = 0;
  const totals: bigint[] = [];
  const counted = live(claims, people, today);
  for (const p of people) {
    const late = overdueFigures(counted.filter((c) => c.personId === p.id), lateOn, rateOf(rates, p.grade, today),
      rates, p.grades, floor);
    count += late.count;
    totals.push(late.total);
  }
  return { count, total: trimmedSum(totals) };
}

/** A person's aged figures (in hundredths): the due of their counting OPEN and PENDING claims, added up as their
 *  due-total adds it (not held to the cap), split by each claim's age on the sheet's today (the days from its
 *  date): 0 to 30 days, 31 to 60 and 61 or more. A claim dated after today is 0 to 30. `mine` are the claims that
 *  may count live. */
export function agedFigures(mine: Claim[], lateOn: Late, pct: string | undefined, rates: Rate[] | undefined,
  grades: GradeSpan[] | undefined, floor: string | undefined): { upTo30: bigint; upTo60: bigint; over60: bigint } {
  const open = mine.filter(counts).filter(outstanding);
  const age = (c: Claim) => (lateOn.today ? Math.round((Date.parse(lateOn.today) - Date.parse(c.date)) / 86_400_000) : 0);
  const sum = (inBucket: (days: number) => boolean) =>
    personDue(open.filter((c) => inBucket(age(c))), pct, rates, grades, floor, lateOn) ?? 0n;
  return { upTo30: sum((d) => d <= 30), upTo60: sum((d) => d >= 31 && d <= 60), over60: sum((d) => d >= 61) };
}

/** A person's settled-total and open-total (in hundredths): the due of their counting SETTLED claims (at their frozen
 *  figures, corrections included) and of their counting OPEN and PENDING claims, each added up as their due-total adds
 *  it (not held to the cap; 0 when none). `mine` are the claims that may count live, so held, deferred and
 *  retired-and-excluded claims are left out as they are from the due-total; the two add up to the uncapped due-total. */
export function settledOpenFigures(mine: Claim[], lateOn: Late, pct: string | undefined, rates: Rate[] | undefined,
  grades: GradeSpan[] | undefined, floor: string | undefined): { settled: bigint; open: bigint } {
  const counting = mine.filter(counts);
  const sum = (part: Claim[]) => personDue(part, pct, rates, grades, floor, lateOn) ?? 0n;
  return { settled: sum(counting.filter((c) => c.status === 'SETTLED')), open: sum(counting.filter(outstanding)) };
}

/**
 * A person's score: their settled figures (in hundredths, see {@link settledOpenFigures}; corrections left out) divided by 100, minus 5 for
 * every overdue claim of theirs that counts, rounded half to even to a whole number.
 */
export function score(settled: bigint, overdueCount: number): bigint {
  // settled is in hundredths, so the score before rounding is (settled - 50000 * count) / 10000
  const n = settled - 50000n * BigInt(overdueCount);
  const d = 10000n;
  let q = n / d; // truncates toward zero
  const r = n - q * d;
  const twice = 2n * (r < 0n ? -r : r);
  if (twice > d || (twice === d && q % 2n !== 0n)) q += n < 0n ? -1n : 1n;
  return q;
}

/**
 * A person's score band from the sheet's score thresholds: HIGH at or above the high one, MID at or
 * above the mid one, else LOW; '' while either threshold is blank.
 */
export function band(value: bigint, mid: string | undefined, high: string | undefined): string {
  const m = mid?.trim() ?? '';
  const h = high?.trim() ?? '';
  if (m === '' || h === '') return '';
  if (value >= BigInt(h)) return 'HIGH';
  if (value >= BigInt(m)) return 'MID';
  return 'LOW';
}

/** The sheet's settled-total and open-total (in hundredths): everyone's figures added up, each trimmed (the single
 *  highest and lowest left out when three or more have one). */
export function settledOpenTotals(claims: Claim[], people: Person[], rates: Rate[] | undefined, floor: string,
  lateOn: Late): { settled: bigint; open: bigint } {
  const counted = live(claims, people, lateOn.today);
  const settled: bigint[] = [];
  const open: bigint[] = [];
  for (const p of people) {
    const f = settledOpenFigures(counted.filter((c) => c.personId === p.id), lateOn, rateOf(rates, p.grade, lateOn.today),
      rates, p.grades, floor);
    settled.push(f.settled);
    open.push(f.open);
  }
  return { settled: trimmedSum(settled), open: trimmedSum(open) };
}

/** The sheet's age buckets (in hundredths): everyone's aged figures simply added up (not trimmed). */
export function agedTotals(claims: Claim[], people: Person[], rates: Rate[] | undefined, floor: string,
  lateOn: Late): { upTo30: bigint; upTo60: bigint; over60: bigint } {
  const counted = live(claims, people, lateOn.today);
  const total = { upTo30: 0n, upTo60: 0n, over60: 0n };
  for (const p of people) {
    const f = agedFigures(counted.filter((c) => c.personId === p.id), lateOn, rateOf(rates, p.grade, lateOn.today),
      rates, p.grades, floor);
    total.upTo30 += f.upTo30;
    total.upTo60 += f.upTo60;
    total.over60 += f.over60;
  }
  return total;
}

/**
 * Read the claim's timeline from the audit file, newest first, exactly as the file holds the lines: those
 * carrying its number, or, for a claim with no number, those naming its person, amount and date together.
 * Run on demand, so every press re-reads the file.
 */
export function useClaimTimeline(sheet: string, id: number) {
  return useMutation({
    mutationFn: () => getJson<string[]>(`${sheetPath(sheet)}/claims/${id}/timeline`),
  });
}
