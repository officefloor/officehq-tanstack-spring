import type { Person } from '../people/usePeople';
import { usePeople } from '../people/usePeople';
import type { Rate } from '../rates/useRates';
import { useRates } from '../rates/useRates';
import { useFloor, useLate } from '../settings/useSettings';
import { useSheetToday } from '../sheet/useSheet';
import type { FloorOn, Late } from './figure';
import { claimDue } from './figure';
import { dueTotalOf } from './dueTotal';
import type { Claim } from './useClaims';
import { counts, overdue, useClaims } from './useClaims';

/** Every status a claim can be in, in the order they are listed. */
export const STATUSES = ['DRAFT', 'OPEN', 'PENDING', 'SETTLED', 'VOID'] as const;
export type Status = (typeof STATUSES)[number];

/** How many of the claims are in each status. */
export function statusCounts(claims: Claim[]): Record<Status, number> {
  const out = Object.fromEntries(STATUSES.map((s) => [s, 0])) as Record<Status, number>;
  for (const c of claims) if (c.status in out) out[c.status as Status] += 1;
  return out;
}

/** The sheet's claims counted per status. */
export function useStatusCounts(sheetId: string): Record<Status, number> {
  return statusCounts(useClaims(sheetId).data ?? []);
}

/**
 * A person's overdue claims that count (OPEN or PENDING, not within a hold unless bound, with their due-by
 * before the sheet's today): how many, and the sum of their dues (late charge included) in hundredths (a claim with no
 * figure adds nothing).
 */
export function overdueOf(person: Person, claims: Claim[], rates: Rate[] | undefined, today: string | undefined,
                          floor: FloorOn, charges: Late): { count: number; total: bigint } {
  const late = claims.filter((c) => c.personId === person.id && counts(c, person, today) && overdue(c, today));
  return {
    count: late.length,
    total: late.reduce((sum, c) => sum + (claimDue(c, person, rates, floor, charges) ?? 0n), 0n),
  };
}

/**
 * The sheet's due-total (everyone's due-total added up, skipping the people whose due-total is n/a) and its
 * overdue count and overdue-total (everyone's added up), in hundredths.
 */
export function useSheetTotals(sheetId: string): { dueTotal: bigint; overdueCount: number; overdueTotal: bigint } {
  const all = useClaims(sheetId).data ?? [];
  const people = usePeople(sheetId).data ?? [];
  const rates = useRates(sheetId).data;
  const today = useSheetToday(sheetId);
  const floor = useFloor(sheetId);
  const charges = useLate(sheetId, today);
  const dueTotal = people.reduce((sum, p) => sum + (dueTotalOf(p, all, rates, today, floor, charges) ?? 0n), 0n);
  const late = people.map((p) => overdueOf(p, all, rates, today, floor, charges));
  return {
    dueTotal,
    overdueCount: late.reduce((n, o) => n + o.count, 0),
    overdueTotal: late.reduce((sum, o) => sum + o.total, 0n),
  };
}
