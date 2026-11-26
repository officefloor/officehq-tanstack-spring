import type { Person } from '../people/usePeople';
import type { Grade } from '../people/usePeople';
import { GRADES, gradeOn, usePeople } from '../people/usePeople';
import type { Rate } from '../rates/useRates';
import { useRates } from '../rates/useRates';
import { useFloor, useLate } from '../settings/useSettings';
import { useSheetToday } from '../sheet/useSheet';
import type { FloorOn, Late } from './figure';
import { claimDue } from './figure';
import type { AgedDue } from './dueTotal';
import { agedDueOf, dueTotalOf, splitDueOf } from './dueTotal';
import type { Claim } from './useClaims';
import { counts, overdue, useClaims } from './useClaims';

/** Every status a claim can be in, in the order they are listed. */
export const STATUSES = ['DRAFT', 'OPEN', 'PENDING', 'SETTLED', 'VOID', 'REVIEW'] as const;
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
 * Per grade (each of `grades`, then any other grade someone is on), the due-totals of the people on it on the sheet's today (retired people left out) added up,
 * in hundredths (an n/a due-total adds nothing): the sheet summary's per-grade due-total.
 */
export function gradeDueTotals(people: Person[], claims: Claim[], rates: Rate[] | undefined, today: string | undefined,
                               floor: FloorOn, charges: Late, grades: Grade[] = GRADES): Record<Grade, bigint> {
  const current = people.filter((p) => !p.retired);
  const all = [...new Set([...grades, ...current.map((p) => gradeOn(p, today))])];
  return Object.fromEntries(all.map((grade) => [grade, current
    .filter((p) => gradeOn(p, today) === grade)
    .reduce((sum, p) => sum + (dueTotalOf(p, claims, rates, today, floor, charges, people) ?? 0n), 0n)])) as Record<Grade, bigint>;
}

/**
 * A person's overdue claims that count (OPEN or PENDING, not within a hold unless bound, with their due-by
 * before the sheet's today): how many, and the sum of their dues (late charge included) in hundredths (a claim with no
 * figure adds nothing).
 */
export function overdueOf(person: Person, claims: Claim[], rates: Rate[] | undefined, today: string | undefined,
                          floor: FloorOn, charges: Late): { count: number; total: bigint } {
  const late = claims.filter((c) => c.personId === person.id && counts(c, person, today) && overdue(c, today, charges.grace));
  return {
    count: late.length,
    total: late.reduce((sum, c) => sum + (claimDue(c, person, rates, floor, charges) ?? 0n), 0n),
  };
}

/**
 * The trimmed sum of the people's figures: when three or more people have a figure, the single highest
 * and the single lowest are left out; otherwise they are all added up.
 */
export function trimmedSum(figures: bigint[]): bigint {
  const sum = figures.reduce((s, f) => s + f, 0n);
  if (figures.length < 3) return sum;
  const max = figures.reduce((m, f) => (f > m ? f : m));
  const min = figures.reduce((m, f) => (f < m ? f : m));
  return sum - max - min;
}

/**
 * The sheet's due-total (the people's due-totals trimmed and added up, skipping the people whose due-total is
 * n/a), its overdue count (everyone's added up) and overdue-total (the people's overdue-totals trimmed and added
 * up), its settled-total and open-total (the people's settled-totals and open-totals trimmed and added up),
 * and its age buckets (the people's age buckets added up, not trimmed), in hundredths. See {@link trimmedSum}.
 */
export function useSheetTotals(sheetId: string): {
  dueTotal: bigint; overdueCount: number; overdueTotal: bigint; settledTotal: bigint; openTotal: bigint; aged: AgedDue;
  /** The people's figures before trimming: the due-totals that are not n/a, and every person's overdue-total. */
  dueFigures: bigint[]; overdueFigures: bigint[];
  /** Every person's settled-total and open-total, before trimming. */
  settledFigures: bigint[]; openFigures: bigint[];
} {
  const all = useClaims(sheetId).data ?? [];
  const people = usePeople(sheetId).data ?? [];
  const rates = useRates(sheetId).data;
  const today = useSheetToday(sheetId);
  const floor = useFloor(sheetId);
  const charges = useLate(sheetId, today);
  const dueFigures = people
    .map((p) => dueTotalOf(p, all, rates, today, floor, charges, people))
    .filter((d): d is bigint => d !== undefined && d !== null);
  const dueTotal = trimmedSum(dueFigures);
  const late = people.map((p) => overdueOf(p, all, rates, today, floor, charges));
  const splits = people.map((p) => splitDueOf(p, all, rates, today, floor, charges, people));
  const aged = people.map((p) => agedDueOf(p, all, rates, today, floor, charges)).reduce<AgedDue>(
    (s, a) => ({ d0to30: s.d0to30 + a.d0to30, d31to60: s.d31to60 + a.d31to60, d61: s.d61 + a.d61 }),
    { d0to30: 0n, d31to60: 0n, d61: 0n });
  const overdueFigures = late.map((o) => o.total);
  const settledFigures = splits.map((d) => d.settled);
  const openFigures = splits.map((d) => d.open);
  return {
    dueTotal,
    dueFigures,
    overdueFigures,
    settledFigures,
    openFigures,
    aged,
    settledTotal: trimmedSum(settledFigures),
    openTotal: trimmedSum(openFigures),
    overdueCount: late.reduce((n, o) => n + o.count, 0),
    overdueTotal: trimmedSum(overdueFigures),
  };
}

/**
 * A person's score: their settled figures (the dues of their SETTLED claims that count and correct nothing, in hundredths) divided by
 * 100, minus 5 for every overdue claim of theirs that counts, rounded half to even to a whole number.
 */
export function scoreOf(settled: bigint, overdueCount: number): bigint {
  // The score in ten-thousandths: settled hundredths / 100 is the score in hundredths of a unit.
  const n = settled - 50000n * BigInt(overdueCount);
  const d = 10000n;
  let q = n / d;
  let r = n % d;
  if (r < 0n) { q -= 1n; r += d; } // floor division
  if (r * 2n > d || (r * 2n === d && q % 2n !== 0n)) q += 1n;
  return q;
}
