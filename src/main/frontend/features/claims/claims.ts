import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** Where a claim is in its life: DRAFT → OPEN → SETTLED, and DRAFT, OPEN or PENDING → VOID. A clerk settling a claim
 *  above the clerk limit puts it PENDING: a steward approves it (SETTLED) or rejects it (back to OPEN). */
export type ClaimStatus = 'DRAFT' | 'OPEN' | 'PENDING' | 'SETTLED' | 'VOID';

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
};

/** Whether a claim counts toward claimed, due-total and every total: only OPEN, PENDING and SETTLED do — except the
 *  OPEN and PENDING claims of a person on hold (`held`: the ids of the people on hold). */
export function counts(c: Claim, held?: Set<number>): boolean {
  if (c.status === 'SETTLED') return true;
  return isOpen(c) && !(held?.has(c.personId) ?? false);
}

/** Under ['sheet', id], so loading the sheet re-reads it from the store. */
export const claimsKey = (sheet: string) => ['sheet', sheet, 'claims'] as const;

/** Every claim on the sheet, newest first. */
export function useClaims(sheet: string) {
  return useQuery({
    queryKey: claimsKey(sheet),
    queryFn: () => getJson<Claim[]>(`/api/sheets/${encodeURIComponent(sheet)}/claims`),
  });
}

/** An amount the form accepts: 0.00 or more, up to two decimals. */
export const AMOUNT = /^\d{1,10}(\.\d{1,2})?$/;

/** An amount the claim form accepts: AMOUNT, or a negative one (a correction). */
export const CLAIM_AMOUNT = /^-?\d{1,10}(\.\d{1,2})?$/;

/** The sum of the counted claims' amounts, with two decimals; added in whole cents so no rounding creeps in. */
export function total(claims: Claim[], held?: Set<number>): string {
  const cents = claims.filter((c) => counts(c, held)).reduce((sum, c) => sum + Math.round(Number(c.amount) * 100), 0);
  return (cents / 100).toFixed(2);
}
