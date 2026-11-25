import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** Where a claim is in its life: DRAFT -> OPEN -> SETTLED, and DRAFT or OPEN -> VOID. */
export type ClaimStatus = 'DRAFT' | 'OPEN' | 'SETTLED' | 'VOID';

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
  number: number | null;
  settledDue: string | null;
  /** The user who opened the claim; null while it is a draft. */
  openedBy: string | null;
  /** Whether the person's last statement bound the claim, to `statedDue` (null: it had no figure). */
  stated: boolean;
  statedDue: string | null;
};

/**
 * Whether the claim keeps a fixed figure, whatever the rates and grades: settled with a figure, or
 * bound by its person's last statement to one.
 */
export function fixedFigure(claim: Claim): string | null {
  if (claim.settledDue !== null) return claim.settledDue;
  return claim.stated ? claim.statedDue : null;
}

/**
 * Only OPEN and SETTLED claims count toward claimed, due-total and every total; while its person
 * is held, only SETTLED ones do.
 */
export function counts(claim: Claim, held = false): boolean {
  return claim.status === 'SETTLED' || (!held && claim.status === 'OPEN');
}

/** A claim's due-by: its date (yyyy-mm-dd) plus the sheet's terms, in days. */
export function dueBy(claim: Claim, terms: number): string {
  const [y, m, d] = claim.date.split('-').map(Number);
  return new Date(Date.UTC(y, m - 1, d + terms)).toISOString().slice(0, 10);
}

/** Whether a claim is overdue: OPEN, with its due-by before the sheet's today. */
export function overdue(claim: Claim, terms: number, today: string | undefined): boolean {
  return claim.status === 'OPEN' && today !== undefined && dueBy(claim, terms) < today;
}

/** The ids of the held people, to tell which people's OPEN claims count. */
export function heldIds(people: { id: number; held: boolean }[] | undefined): Set<number> {
  return new Set((people ?? []).filter((p) => p.held).map((p) => p.id));
}

export const claimsKey = (sheetId: string) => ['sheet', sheetId, 'claims'] as const;

/** Every claim on the sheet, newest first. */
export function useClaims(sheetId: string) {
  return useQuery({
    queryKey: claimsKey(sheetId),
    queryFn: () => getJson<Claim[]>(`/api/sheets/${encodeURIComponent(sheetId)}/claims`),
  });
}

/** A two-decimal amount in whole cents, so sums are exact. */
function cents(amount: string): number {
  const [whole, frac = ''] = amount.split('.');
  return Number(whole) * 100 + Number((frac + '00').slice(0, 2));
}

/**
 * The sum of the amounts of the claims that count (OPEN and SETTLED; only SETTLED for a held
 * person), shown with two decimals.
 */
export function claimedTotal(claims: Claim[], held: Set<number> = new Set()): string {
  const total = claims.filter((c) => counts(c, held.has(c.personId))).reduce((sum, c) => sum + cents(c.amount), 0);
  return `${Math.floor(total / 100)}.${String(total % 100).padStart(2, '0')}`;
}
