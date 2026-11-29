import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { liveKey, useLiveReads } from '../../api/liveReads';
import type { GradeOn } from '../people/people';
import { hundredths, rateOn, roundsHalfUp, type Late, type Rate } from '../rates/rates';

/** Where a claim is in its life: DRAFT → OPEN → SETTLED, and DRAFT, OPEN or PENDING → VOID (a steward may also void a
 *  SETTLED claim within 7 days of its settlement). A DRAFT may be DELETED — counted nowhere, not edited, opened or voided —
 *  and restored to DRAFT on the sheet-today it was deleted. A clerk settling a claim
 *  above the clerk limit puts it PENDING: a steward approves it (SETTLED) or rejects it (back to OPEN). Opening a claim
 *  whose due is above the review threshold in force on its date puts it in REVIEW (unnumbered, counted in no total, not
 *  edited, settled or split; it may be voided) until a steward reviews it (OPEN). */
export type ClaimStatus = 'DRAFT' | 'OPEN' | 'PENDING' | 'SETTLED' | 'VOID' | 'DELETED' | 'REVIEW';

/** Whether a claim is open: OPEN, or PENDING (open while it waits for a steward). */
export function isOpen(c: { status?: string }): boolean {
  return c.status === 'OPEN' || c.status === 'PENDING';
}

/**
 * A claim as the store holds it: the amount with two decimals, the date as YYYY-MM-DD, its status,
 * its number on the sheet — given when opened, null while DRAFT, kept once VOID — and the due fixed
 * when it was settled (null when not settled, or settled while its grade had no rate: then it stays live),
 * and who opened it (null while never opened) — that user may not settle it; whether its person's latest
 * statement bound it (`stated`) and the figure it bound it to (`statedDue`; null when unbound, or bound while n/a).
 */
export type Claim = {
  id: number;
  personId: number;
  amount: string;
  date: string;
  note: string;
  status: ClaimStatus;
  /** The sheet-wide number ("1", "2", ...) or, numbered within a period, <period name>-<n> / X-<n>. */
  number: string | null;
  settledDue: string | null;
  openedBy: string | null;
  /** Who last edited the claim; null when never edited. Like its opener, they may not settle or approve it. */
  editedBy: string | null;
  stated: boolean;
  statedDue: string | null;
  /** A correction (a negative amount): the number of the SETTLED claim of the same person it corrects; else null. */
  corrects: string | null;
  /** The date that decides how its live figures round: its own date, or for a correction that of the claim it corrects. */
  roundDate: string;
  /** The date it is due by: fixed when it was created, from the terms of its person's grade in force on its date. */
  dueBy: string;
  /** Its status log, oldest first: one line per status it has had, as `<STATUS> by <user> on <date> due=<due>`. */
  log: string[];
  /** Whether it is deferred on the sheet's today: OPEN, deferred until a date after today and bound by no statement
   *  (a bound claim's deferral takes effect once the binding ends). While deferred it counts in no total, is not overdue, cannot be settled and is left unbound by a statement. */
  deferred: boolean;
  /** The date it was last deferred until (kept once that date is reached); null when never deferred. */
  deferredUntil: string | null;
  /** How many proofs it carries. A claim whose due is above the proof threshold in force on its date cannot be settled
   *  or approved while it has none. */
  proofs: number;
  /** How many of its proofs are receipts (a proof added with no kind chosen is a receipt). */
  proofsReceipt: number;
  /** How many of its proofs are photos. */
  proofsPhoto: number;
  /** A claim split off another: the number of the claim it was split from; else null. */
  splitFrom: string | null;
  /** Who has the claim's editor open on the sheet's today, locking it for everyone else; null when unlocked. */
  lockedBy: string | null;
  /** Whether it was added while the period its date falls in was soft-closed. */
  lateEntry: boolean;
  /** The last day (the sheet's today then) a reminder was written for it; null when never reminded. */
  remindedOn: string | null;
  /** Whether a steward waived its late charge: from then on it bears none, whatever its overdue state. */
  waived?: boolean;
  /** Whether it is held: a marker only: it still counts in every total. */
  held?: boolean;
  /** Its external reference (trimmed), used at most once on the sheet whatever its case; null when none. */
  ref: string | null;
  /** Its tags: trimmed, lower-cased, repeats dropped, sorted. */
  tags: string[];
  /** The reason it was voided with, from the sheet's void reasons; null when none was given. */
  voidReason: string | null;
  /** Its comments, oldest first: one line per comment, as `<user> on <date>: <text>` (the sheet's today when written). */
  comments: string[];
  /** Its lines, oldest first, as `<label> <qty> x <unit>`; with lines, its amount is their quantities times unit amounts, added up. */
  lines: string[];
  /** The day (the sheet's today then) it last went to REVIEW; null when never in review. */
  reviewOn: string | null;
  pendingOn: string | null;
  /** The user a steward assigned its review to (trimmed); null when never assigned. Kept once it leaves REVIEW. */
  reviewAssigned?: string | null;
  /** The bulk settle batch that settled it (to SETTLED or PENDING); null when settled one at a time, or never. */
  settleBatch: number | null;
  /** Its place in the order claims are added and forward-only rates saved: a forward-only rate applies to it only when
   *  saved before it was added (its `forwardSeq` is less). */
  addedSeq: number;
  /** The people it is shared with, in the order they were added: each holder and their percent of its due (two
   *  decimals). A holder's part is the amount times their share / 100 times the rate of their own grade in force on
   *  its date / 100, rounded like the claim (a settled claim: its settled due times the share / 100); its own person
   *  keeps the due less the holders' parts. */
  shares?: ClaimShare[];
};

/** A share of a claim: the holder's person id and their percent (two decimals). */
export type ClaimShare = { personId: number; share: string };

/** How a holder's part is worked out: each holder's grades by person id (undefined: not on the sheet), the sheet's
 *  rates, and what decides how the claim rounds. */
export type PartBasis = { gradeOf: (personId: number) => GradeOn | undefined; rates: Rate[] | undefined; late?: Late };

/** A holder's part of a claim, in hundredths: a settled claim keeps its parts as frozen (its settled due times the
 *  share / 100, rounded half to even); otherwise the claim's amount times their share / 100 times the rate of the
 *  holder's own grade in force on the claim's date / 100, rounded like the claim; undefined when that grade has no rate. */
function holderPart(c: Claim, s: ClaimShare, basis: PartBasis): bigint | undefined {
  if (c.settledDue !== null) return shareOf(hundredths(c.settledDue), s.share);
  const grade = basis.gradeOf(s.personId);
  const rate = grade === undefined ? undefined : rateOn(basis.rates, grade(c.date), c.date, c.addedSeq);
  if (rate === undefined) return undefined;
  // amount (hundredths) x share (hundredths of a percent) x rate (hundredths of a percent): 1e8 of a hundredth
  const product = hundredths(c.amount) * hundredths(s.share) * hundredths(rate);
  const neg = product < 0n;
  const abs = neg ? -product : product;
  const unit = 100_000_000n;
  let q = abs / unit;
  const r = abs % unit;
  const half = unit / 2n;
  if (r > half || (r === half && (roundsHalfUp(c, basis.late) || q % 2n === 1n))) q += 1n;
  return neg ? -q : q;
}

/** A person's part, in hundredths, of a claim's due (hundredths; undefined: n/a): for its own person the due less the
 *  holders' parts (0.00 for a holder whose grade has no rate); for a holder their part ({@link holderPart}; undefined
 *  when their grade has no rate); otherwise undefined. */
export function partOf(c: Claim, personId: number, due: bigint | undefined, basis: PartBasis): bigint | undefined {
  if (due === undefined) return undefined;
  const shares = c.shares ?? [];
  if (c.personId === personId) return shares.reduce((d, s) => d - (holderPart(c, s, basis) ?? 0n), due);
  const mine = shares.find((s) => s.personId === personId);
  return mine === undefined ? undefined : holderPart(c, mine, basis);
}

/** A due (hundredths) times a share (two decimals) divided by 100, rounded half to even; in hundredths. */
function shareOf(due: bigint, share: string): bigint {
  const [w, f = ''] = share.trim().split('.');
  const pct = BigInt(w || '0') * 100n + BigInt((f + '00').slice(0, 2));
  const product = due * pct;
  const neg = product < 0n;
  const abs = neg ? -product : product;
  let q = abs / 10000n;
  const r = abs % 10000n;
  if (r > 5000n || (r === 5000n && q % 2n === 1n)) q += 1n;
  return neg ? -q : q;
}

/** Whether a claim concerns a person: theirs, or shared with them. */
export function concerns(c: Claim, personId: number): boolean {
  return c.personId === personId || (c.shares ?? []).some((s) => s.personId === personId);
}

/** A hold on a person, from `from` (null: from the beginning of time) to `to` (null: open-ended), both inclusive. */
export type Hold = { from: string | null; to: string | null; retired?: boolean };

/** The holds of the people on the sheet, by person id. */
export type Held = Map<number, Hold[]>;

/** Whether a hold covers a date (YYYY-MM-DD). */
export const covers = (h: Hold, date: string): boolean =>
  (h.from === null || h.from <= date) && (h.to === null || date <= h.to);

/** Whether a claim counts toward claimed, due-total and every total: only OPEN, PENDING and SETTLED do. A hold (the
 *  claim's own or one of its person's, `held`) takes nothing out of any total — it only bears on the pools' cuts —
 *  except a retirement reached: an OPEN or PENDING claim of such a person not bound by a statement counts in none (as
 *  {@link countsClaimed}). A deferred claim (one settled while a statement bound it, too, once unbound) counts in none. */
export function counts(c: Claim, held?: Held): boolean {
  if (c.deferred) return false;
  if (c.status === 'SETTLED') return true;
  if (!isOpen(c)) return false;
  if (!c.stated && (held?.get(c.personId) ?? []).some((h) => h.retired)) return false;
  return !c.deferred;
}

/** How many REVIEW claims are assigned to the user. */
export function reviewsAssignedTo(claims: Claim[], user: string | null | undefined): number {
  if (!user) return 0;
  return claims.filter((c) => c.status === 'REVIEW' && c.reviewAssigned === user.trim()).length;
}

/** Under ['sheet', id], so loading the sheet re-reads it from the store. */
export const claimsKey = (sheet: string) => ['sheet', sheet, 'claims'] as const;

/** Every claim on the sheet, newest first. */
export function useClaims(sheet: string) {
  const live = useLiveReads();
  return useQuery({
    queryKey: liveKey(claimsKey(sheet), live),
    queryFn: () => getJson<Claim[]>(`/api/sheets/${encodeURIComponent(sheet)}/claims`, live),
  });
}

/** Under ['sheet', id], so loading the sheet re-reads it from the store. */
export const tagsKey = (sheet: string) => ['sheet', sheet, 'tags'] as const;

/** Every tag ever used on the sheet, sorted. */
export function useTags(sheet: string) {
  return useQuery({
    queryKey: tagsKey(sheet),
    queryFn: () => getJson<string[]>(`/api/sheets/${encodeURIComponent(sheet)}/tags`),
  });
}

/** An amount the form accepts: 0.00 or more, up to two decimals. */
export const AMOUNT = /^\d{1,10}(\.\d{1,2})?$/;

/** An amount the claim form accepts: AMOUNT, or a negative one (a correction). */
export const CLAIM_AMOUNT = /^-?\d{1,10}(\.\d{1,2})?$/;

/** Whether a claim counts toward claimed and the claimed-total: as `counts`. An OPEN or PENDING claim (not
 *  bound by a statement) of a person whose retirement date is reached (`retired`: their ids) counts in none. */
export const countsClaimed = (c: Claim, retired?: Set<number>): boolean =>
  counts(c) && (c.stated || !isOpen(c) || !retired?.has(c.personId));

/** The sum of the claimed claims' amounts (held ones included; `retired`: as `countsClaimed`), leaving out corrections (claims that correct another),
 *  with two decimals; added in whole cents so no rounding creeps in. */
export function total(claims: Claim[], retired?: Set<number>): string {
  const cents = claims.filter((c) => countsClaimed(c, retired) && !c.corrects).reduce((sum, c) => sum + Math.round(Number(c.amount) * 100), 0);
  return (cents / 100).toFixed(2);
}

/** Under ['sheet', id], so loading the sheet re-reads it from the store. */
export const voidReasonsKey = (sheet: string) => ['sheet', sheet, 'void-reasons'] as const;

/** The sheet's void reasons, in the order they were added. While there are any, a void needs one of them. */
export function useVoidReasons(sheet: string) {
  return useQuery({
    queryKey: voidReasonsKey(sheet),
    queryFn: () => getJson<string[]>(`/api/sheets/${encodeURIComponent(sheet)}/void-reasons`),
  });
}
