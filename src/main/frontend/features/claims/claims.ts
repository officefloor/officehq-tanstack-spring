import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { useCurrentSheet } from '../session/session';

export type ClaimStatus = 'DRAFT' | 'OPEN' | 'PENDING' | 'SETTLED' | 'VOID';

/** Whether a claim is open: OPEN, or PENDING a steward's approval (handled like OPEN). */
export function isOpen(status: string): boolean {
  return status === 'OPEN' || status === 'PENDING';
}

export type Claim = { id: number; personId: number; amount: string; date: string; note: string; status: ClaimStatus; number: string | null; settledDue: string | null; openedBy: string | null; stated: boolean; statedDue: string | null; corrects: string | null; roundOn?: string; dueBy?: string | null; log?: string[]; deferred?: boolean; deferredUntil?: string | null; proofs?: number };

/** One hold on a person: from its from-date to its to-date, both inclusive (null: open-ended). */
export type Hold = { from: string | null; to: string | null };

/** The holds of each person on hold, by person id (from the sheet's people). */
export type Held = ReadonlyMap<number, ReadonlyArray<Hold>>;

/** The holds of the people on hold (from the sheet's people), by person id. */
export function heldIds(people: ReadonlyArray<{ id: number; holds?: Hold[] }>): Held {
  return new Map(people.filter((p) => (p.holds ?? []).length > 0).map((p) => [p.id, p.holds ?? []]));
}

const NONE_HELD: Held = new Map();

/** Whether a date (yyyy-mm-dd) falls within a hold. */
function covers(h: Hold, date: string): boolean {
  return (h.from === null || date >= h.from) && (h.to === null || date <= h.to);
}

/**
 * Only OPEN (and PENDING) and SETTLED claims count toward claimed, due-total and every total — except that a
 * person's OPEN claims dated within one of their holds (in `held`) count in none of them, unless bound by a
 * statement. An OPEN claim deferred (until a date after the sheet's today) counts in none of them.
 */
export function counts(c: Claim, held: Held = NONE_HELD): boolean {
  if (c.status === 'SETTLED') return true;
  if (!isOpen(c.status)) return false;
  if (c.deferred) return false;
  const bound = c.stated && c.status !== 'PENDING';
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

/** The amounts of the claims that count (SETTLED, and OPEN unless dated within a hold of their person) added up exactly (in cents), shown with two decimals. */
export function sumAmounts(claims: Claim[], held: Held = NONE_HELD): string {
  const cents = claims.filter((c) => counts(c, held)).reduce((t, c) => t + Math.round(Number(c.amount) * 100), 0);
  return (cents / 100).toFixed(2);
}
