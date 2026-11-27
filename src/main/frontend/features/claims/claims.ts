import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { useCurrentSheet } from '../session/session';

export type ClaimStatus = 'DRAFT' | 'OPEN' | 'PENDING' | 'SETTLED' | 'VOID';

/** Whether a claim is open: OPEN, or PENDING a steward's approval (handled like OPEN). */
export function isOpen(status: string): boolean {
  return status === 'OPEN' || status === 'PENDING';
}

export type Claim = { id: number; personId: number; amount: string; date: string; note: string; status: ClaimStatus; number: string | null; settledDue: string | null; openedBy: string | null; stated: boolean; statedDue: string | null; corrects: string | null; roundOn?: string; dueBy?: string | null; log?: string[] };

/** The ids of the people on hold (from the sheet's people). */
export function heldIds(people: ReadonlyArray<{ id: number; held: boolean }>): ReadonlySet<number> {
  return new Set(people.filter((p) => p.held).map((p) => p.id));
}

const NONE_HELD: ReadonlySet<number> = new Set();

/**
 * Only OPEN (and PENDING) and SETTLED claims count toward claimed, due-total and every total — except that the
 * OPEN claims of a person on hold (their id in `held`) count in none of them.
 */
export function counts(c: Claim, held: ReadonlySet<number> = NONE_HELD): boolean {
  if (c.status === 'SETTLED') return true;
  return isOpen(c.status) && !held.has(c.personId);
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

/** The amounts of the claims that count (SETTLED, and OPEN unless their person is held) added up exactly (in cents), shown with two decimals. */
export function sumAmounts(claims: Claim[], held: ReadonlySet<number> = NONE_HELD): string {
  const cents = claims.filter((c) => counts(c, held)).reduce((t, c) => t + Math.round(Number(c.amount) * 100), 0);
  return (cents / 100).toFixed(2);
}
