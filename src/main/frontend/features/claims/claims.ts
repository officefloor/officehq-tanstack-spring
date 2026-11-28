import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { useCurrentSheet } from '../session/session';

export type ClaimStatus = 'DRAFT' | 'OPEN' | 'PENDING' | 'SETTLED' | 'VOID' | 'DELETED' | 'REVIEW';

/** Whether a claim is open: OPEN, or PENDING a steward's approval (handled like OPEN). */
export function isOpen(status: string): boolean {
  return status === 'OPEN' || status === 'PENDING';
}

export type Claim = { proofsReceipt?: number; proofsPhoto?: number; id: number; personId: number; amount: string; date: string; note: string; status: ClaimStatus; number: string | null; settledDue: string | null; openedBy: string | null; stated: boolean; statedDue: string | null; corrects: string | null; roundOn?: string; dueBy?: string | null; log?: string[]; deferred?: boolean; deferredUntil?: string | null; proofs?: number; history?: StatusChange[]; splitFrom?: string | null; lockedBy?: string | null; lateEntry?: boolean; remindedOn?: string | null; ref?: string | null; tags?: string | null; voidReason?: string | null; comments?: string[]; settleBatch?: number | null; lines?: string[]; addedSeq?: number | null; waived?: boolean; held?: boolean; shares?: ClaimShare[]; ownerGrade?: string | null; ownerRetired?: boolean; reviewAssigned?: string | null };

/** One share of a claim: the holder (by id and name), their percent (two decimals), and their grade on the claim's date. */
export type ClaimShare = { personId: number; name: string; pct: string; grade?: string | null };

/** One status a claim took (from its status log), on the sheet's today then (yyyy-mm-dd). */
export type StatusChange = { status: ClaimStatus; on: string };

/** One hold on a person: from its from-date to its to-date, both inclusive (null: open-ended). */
export type Hold = { from: string | null; to: string | null };

/** The holds of each person on hold, by person id (from the sheet's people). */
export type Held = ReadonlyMap<number, ReadonlyArray<Hold>>;

/** A hold that covers every date. */
const WHOLE: Hold = { from: null, to: null };

/**
 * The people whose claims leave the live totals, by person id: a hold no longer takes any claim out of
 * a total (it only takes the person's cut out of the pools), so these are only the people whose
 * retirement date is reached on the sheet's today (`retiredNow`), as a hold covering every date: their
 * OPEN (and PENDING) claims, unless bound by a statement, leave every live total.
 */
export function heldIds(people: ReadonlyArray<{ id: number; holds?: Hold[]; retiredNow?: boolean }>): Held {
  return retiredIds(people);
}

const NONE_HELD: Held = new Map();

/**
 * The people whose retirement date is reached on the sheet's today, by person id, as a hold covering
 * every date: unlike a hold, retirement still takes their open, unbound claims out of claimed.
 */
export function retiredIds(people: ReadonlyArray<{ id: number; retiredNow?: boolean }>): Held {
  return new Map(people.filter((p) => p.retiredNow).map((p) => [p.id, [WHOLE]]));
}

/** Whether a date (yyyy-mm-dd) falls within a hold. */
function covers(h: Hold, date: string): boolean {
  return (h.from === null || date >= h.from) && (h.to === null || date <= h.to);
}

/**
 * Only OPEN (and PENDING) and SETTLED claims count toward claimed, due-total and every total — except that a
 * retired person's OPEN claims (in `held`, see {@link heldIds}) count in none of them, unless bound by a
 * statement. A hold (a person's or a claim's own) takes no claim out of any total. A claim deferred
 * (until a date after the sheet's today, and bound by no statement) counts in none of them.
 */
export function counts(c: Claim, held: Held = NONE_HELD): boolean {
  // a claim settled while a statement bound it keeps its deferral, which takes effect once unbound
  if (c.status === 'SETTLED') return !c.deferred;
  if (!isOpen(c.status)) return false;
  if (c.deferred) return false;
  const bound = c.stated;
  return bound || !(held.get(c.personId) ?? []).some((h) => covers(h, c.date));
}

/**
 * Whether a claim is review-late: it is REVIEW, the sheet has a review SLA (days), and its review day
 * (the sheet's today when it last went to REVIEW, from its status log) plus the SLA is before today.
 */
export function isReviewLate(c: Claim, sla: number | null | undefined, today: string): boolean {
  if (c.status !== 'REVIEW' || sla === null || sla === undefined || !today) return false;
  const history = c.history ?? [];
  let reviewDay: string | undefined;
  for (const h of history) if (h.status === 'REVIEW') reviewDay = h.on;
  if (reviewDay === undefined) return false;
  const d = new Date(`${reviewDay}T00:00:00Z`);
  d.setUTCDate(d.getUTCDate() + sla);
  return d.toISOString().slice(0, 10) < today;
}

/**
 * Whether a claim is pending-late: it is PENDING, the sheet has a pending SLA (days), and its pending day
 * (the sheet's today when it last went to PENDING, from its status log) plus the SLA is before today.
 */
export function isPendingLate(c: Claim, sla: number | null | undefined, today: string): boolean {
  if (c.status !== 'PENDING' || sla === null || sla === undefined || !today) return false;
  const history = c.history ?? [];
  let pendingDay: string | undefined;
  for (const h of history) if (h.status === 'PENDING') pendingDay = h.on;
  if (pendingDay === undefined) return false;
  const d = new Date(`${pendingDay}T00:00:00Z`);
  d.setUTCDate(d.getUTCDate() + sla);
  return d.toISOString().slice(0, 10) < today;
}

/**
 * The status a claim had at the end of a day (yyyy-mm-dd), as its status log records it: the last
 * status it took on or before that day; undefined when it was added after it. A claim with no log is
 * taken as it is now.
 */
export function statusAsOf(c: Claim, day: string): ClaimStatus | undefined {
  const history = c.history ?? [];
  if (history.length === 0) return c.status;
  let status: ClaimStatus | undefined;
  for (const h of history) if (h.on <= day) status = h.status;
  return status;
}

/**
 * Whether a claim counts as it stood at the end of a day: by the status it had then (SETTLED, OPEN or
 * PENDING), less an open (then) claim dated within a hold of its person unless bound by a statement,
 * and less a claim deferred now — the live rules.
 */
export function countsAsOf(c: Claim, day: string, held: Held = NONE_HELD): boolean {
  const status = statusAsOf(c, day);
  if (status === undefined) return false;
  if (status === 'SETTLED') return !c.deferred;
  if (!isOpen(status)) return false;
  if (c.deferred) return false;
  // retirement leaves out, as the live rules say, only a claim that is still open now
  if (!isOpen(c.status)) return true;
  const bound = c.stated;
  return bound || !(held.get(c.personId) ?? []).some((h) => covers(h, c.date));
}

export const claimsKey = (sheet: string) => ['sheet', sheet, 'claims'] as const;

/** Every claim on the active sheet, newest first. Kept under ['sheet', id]. */
export function useClaims() {
  const [sheet] = useCurrentSheet();
  return useQuery({
    queryKey: claimsKey(sheet),
    queryFn: () => getJson<Claim[]>(`/api/sheets/${encodeURIComponent(sheet)}/claims`),
    enabled: sheet !== '',
  });
}

export const tagsKey = (sheet: string) => [...claimsKey(sheet), 'tags'] as const;

/** Every tag ever used on the active sheet, sorted. Kept under the claims' key, so it is re-read with them. */
export function useSheetTags() {
  const [sheet] = useCurrentSheet();
  return useQuery({
    queryKey: tagsKey(sheet),
    queryFn: () => getJson<string[]>(`/api/sheets/${encodeURIComponent(sheet)}/tags`),
    enabled: sheet !== '',
  });
}

/** A claim's tags (stored comma separated, sorted). */
export function tagsOf(c: Claim): string[] {
  return c.tags ? c.tags.split(',') : [];
}

/** Whether a claim corrects another (a negative amount giving the number of the claim it corrects). */
export function isCorrection(c: Claim): boolean {
  return Number(c.amount) < 0 || (c.corrects != null && c.corrects.trim() !== '');
}

/**
 * Whether a claim counts toward claimed: as {@link counts} (a hold takes no claim out of any total).
 * `retired` gives the people whose retirement leaves their open, unbound claims out (see {@link retiredIds}).
 */
export function countsClaimed(c: Claim, retired: Held = NONE_HELD): boolean {
  return counts({ ...c, held: false }, retired);
}

/** The amounts of the claims that count toward claimed (see {@link countsClaimed}), leaving out corrections, added up exactly (in cents), shown with two decimals. */
export function sumAmounts(claims: Claim[], retired: Held = NONE_HELD): string {
  const cents = claims.filter((c) => countsClaimed(c, retired) && !isCorrection(c)).reduce((t, c) => t + Math.round(Number(c.amount) * 100), 0);
  return (cents / 100).toFixed(2);
}

/** How many days back from the sheet's today (inclusive of it) a claim makes its person active. */
export const ACTIVE_DAYS = 30;

/** A yyyy-mm-dd date moved by a number of days. */
function plusDays(date: string, days: number): string {
  const d = new Date(`${date}T00:00:00Z`);
  d.setUTCDate(d.getUTCDate() + days);
  return d.toISOString().slice(0, 10);
}

/**
 * Whether a person is active: they have an OPEN (or PENDING) claim that counts dated within the
 * ACTIVE_DAYS days up to and including the sheet's today.
 */
export function isActive(personId: number, claims: ReadonlyArray<Claim>, held: Held, today: string): boolean {
  if (today === '') return false;
  const from = plusDays(today, 1 - ACTIVE_DAYS);
  return claims.some(
    (c) => c.personId === personId && isOpen(c.status) && counts(c, held) && c.date >= from && c.date <= today,
  );
}
