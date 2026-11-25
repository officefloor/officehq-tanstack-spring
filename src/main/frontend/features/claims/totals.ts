import { claimedClaims, gradeOn, liveClaims, usePeople } from '../people/people';
import type { Person } from '../people/people';
import { useRates } from '../rates/rates';
import type { Rate } from '../rates/rates';
import { useSheetToday } from '../sheet/sheet';
import { capCents, floorCents, lateTerms as lateTermsOf, useCapCents, useFloorCents, useLateTerms } from '../settings/settings';
import type { Settings } from '../settings/settings';
import { agedDueCents, cappedCents, claimDueCents, counts, overdue, personDueCents, settledOpenCents, shareMovesOf, useClaims, useSheetTags } from './claims';
import type { Claim, DatedCap } from './claims';
import { personCutCents, usePools } from '../pools/pools';
import type { Pool } from '../pools/pools';

/** Every claim status, in the order shown. */
export const STATUSES = ['DRAFT', 'OPEN', 'PENDING', 'SETTLED', 'VOID', 'REVIEW'] as const;

/** How many of the given claims have each status. */
export function statusCounts(claims: Claim[]): Record<(typeof STATUSES)[number], number> {
  const counts = Object.fromEntries(STATUSES.map((s) => [s, 0])) as Record<(typeof STATUSES)[number], number>;
  for (const c of claims) {
    if (c.status in counts) counts[c.status as (typeof STATUSES)[number]] += 1;
  }
  return counts;
}

/** The people's figures added up, leaving out the single highest and the single lowest when there
 *  are three or more. */
export function trimmedSum(figures: bigint[]): bigint {
  const sum = figures.reduce((a, b) => a + b, 0n);
  if (figures.length < 3) return sum;
  const max = figures.reduce((a, b) => (b > a ? b : a));
  const min = figures.reduce((a, b) => (b < a ? b : a));
  return sum - max - min;
}

// A sheet's due-total and overdue-total from the claims that count: everyone's capped due-total
// added up (n/a skipped), and everyone's overdue-total added up, each trimmed (see trimmedSum).
function dueAndOverdue(people: Person[], claims: Claim[], rates: Rate[] | undefined, today: string,
  floor: ReturnType<typeof floorCents>, lateTerms: ReturnType<typeof lateTermsOf>, cap: DatedCap, pools: Pool[]) {
  const moves = shareMovesOf(claims, people, rates, floor, lateTerms);
  const dues = people
    .map((p) => {
      const own = claims.filter((c) => c.personId === p.id);
      return cappedCents(personDueCents(own, rates, p.grades, today, floor, lateTerms, moves.get(p.id)), cap, personCutCents(pools, p.id), own);
    })
    .filter((d): d is bigint => d !== undefined);
  const dueCents = trimmedSum(dues);
  // Every person's overdue-total is a figure (0 with nothing overdue).
  const overdueFigures = people.map((p) => overdue(claims.filter((c) => c.personId === p.id), lateTerms, () => p.grades,
    (c) => claimDueCents(c, rates, p.grades, floor, lateTerms)).cents);
  const overdueCents = trimmedSum(overdueFigures);
  return { dueCents, overdueCents, dueFigures: dues, overdueFigures };
}

/** One sheet's people count, due-total and overdue-total exactly as that sheet's own header shows
 *  them, from the sheet's data as read from the store and the sheet's own today. */
export function sheetFigures(data: { today: string; people: Person[]; claims: Claim[]; rates: Rate[]; settings: Settings; pools: Pool[] }) {
  const claims = liveClaims(data.claims, data.people, data.today);
  const { dueCents, overdueCents, dueFigures, overdueFigures } = dueAndOverdue(data.people, claims, data.rates, data.today,
    floorCents(data.settings), lateTermsOf(data.settings, data.today), capCents(data.settings, data.today), data.pools);
  // Per grade, as the sheet's summary shows it: the due-totals of the people on it on the sheet's
  // today (retired people left out), added up (n/a skipped); per status, how many claims have it.
  const floor = floorCents(data.settings);
  const lateTerms = lateTermsOf(data.settings, data.today);
  const cap = capCents(data.settings, data.today);
  const moves = shareMovesOf(claims, data.people, data.rates, floor, lateTerms);
  const gradeCents: Record<string, bigint> = { A: 0n, B: 0n, C: 0n };
  for (const p of data.people) {
    if (p.retired) continue;
    const grade = data.today !== '' ? gradeOn(p.grades, data.today) : p.grade;
    if (!grade) continue;
    const live = liveClaims(data.claims.filter((c) => c.personId === p.id), [p], data.today);
    gradeCents[grade] = (gradeCents[grade] ?? 0n) + (cappedCents(personDueCents(live, data.rates, p.grades, data.today, floor, lateTerms, moves.get(p.id)), cap, personCutCents(data.pools, p.id), live) ?? 0n);
  }
  // Each person's names (their name and aliases), so people can be matched across sheets.
  const names = data.people.map((p) => [p.name, ...(p.aliases ?? [])]);
  // How many overdue claims count, exactly as the sheet's own totals count them.
  const grades = new Map(data.people.map((p) => [p.id, p.grades]));
  const overdueCount = overdue(claims.filter((c) => grades.has(c.personId)), lateTerms, (c) => grades.get(c.personId) ?? [],
    (c) => claimDueCents(c, data.rates, grades.get(c.personId) ?? [], floor, lateTerms)).count;
  // Each person's settled-, open- and cut total, untrimmed (as their row shows them).
  const settledFigures: bigint[] = [];
  const openFigures: bigint[] = [];
  const cutFigures: bigint[] = [];
  for (const p of data.people) {
    const own = claims.filter((c) => c.personId === p.id);
    const split = settledOpenCents(own, (c: Claim) => claimDueCents(c, data.rates, p.grades, floor, lateTerms), moves.get(p.id));
    settledFigures.push(split.settled);
    openFigures.push(split.open);
    cutFigures.push(personCutCents(data.pools, p.id));
  }
  return { peopleCount: data.people.length, dueCents, overdueCents, dueFigures, overdueFigures, settledFigures, openFigures, cutFigures, names, gradeCents, statusCounts: statusCounts(data.claims), overdueCount };
}

// The sheet's totals: everyone's due-total added up (a person whose due-total is n/a is skipped),
// trimmed of the highest and lowest person's figure when three or more have one (see trimmedSum),
// and the overdue claims that count across everyone. One computation, shared by every panel that
// shows them, so they always agree.
export function useSheetTotals(sheetId: string) {
  const people = usePeople(sheetId).data ?? [];
  const today = useSheetToday();
  // A retired person's OPEN claims count in no total (a hold takes nothing out).
  const allClaims = useClaims(sheetId).data ?? [];
  const claims = liveClaims(allClaims, people, today);
  const rates = useRates(sheetId).data;
  const floor = useFloorCents(sheetId);
  const lateTerms = useLateTerms(sheetId);
  const cap = useCapCents(sheetId);
  const pools = usePools(sheetId).data ?? [];
  const { dueCents, overdueCents } = dueAndOverdue(people, claims, rates, today, floor, lateTerms, cap, pools);
  const grades = new Map(people.map((p) => [p.id, p.grades]));
  const late = overdue(claims.filter((c) => grades.has(c.personId)), lateTerms, (c) => grades.get(c.personId) ?? [],
    (c) => claimDueCents(c, rates, grades.get(c.personId) ?? [], floor, lateTerms));
  // Everyone's settled- and open-totals added up, each trimmed (see trimmedSum).
  const settledFigures: bigint[] = [];
  const openFigures: bigint[] = [];
  // Everyone's age buckets (0–30, 31–60, 61+ days) simply added up (not trimmed).
  const agedCents: [bigint, bigint, bigint] = [0n, 0n, 0n];
  const moves = shareMovesOf(claims, people, rates, floor, lateTerms);
  for (const p of people) {
    const own = claims.filter((c) => c.personId === p.id);
    const dueOf = (c: Claim) => claimDueCents(c, rates, p.grades, floor, lateTerms);
    const split = settledOpenCents(own, dueOf, moves.get(p.id));
    settledFigures.push(split.settled);
    openFigures.push(split.open);
    const aged = agedDueCents(own, today, dueOf);
    for (let i = 0; i < 3; i++) agedCents[i] += aged[i];
  }
  const settledCents = trimmedSum(settledFigures);
  const openCents = trimmedSum(openFigures);
  // Per tag ever used on the sheet: the dues of the claims that count which carry it, or whose
  // person carries it (once each; a claim with several tags counts in each); a claim with no figure
  // is skipped.
  const personTags = new Map(people.map((p) => [p.id, p.tags ?? []]));
  const tagDues = (useSheetTags(sheetId).data ?? []).map((tag) => ({
    tag,
    cents: claims
      .filter((c) => counts(c) && ((c.tags ?? []).includes(tag) || (personTags.get(c.personId) ?? []).includes(tag)) && grades.has(c.personId))
      .reduce((sum, c) => sum + (claimDueCents(c, rates, grades.get(c.personId) ?? [], floor, lateTerms) ?? 0n), 0n),
  }));
  // Per calendar month (yyyy-mm) any claim on the sheet is dated in, oldest first: the dues of the
  // claims dated in it that count; a claim with no figure is skipped.
  const months = [...new Set(allClaims.map((c) => c.date?.slice(0, 7)).filter((m): m is string => !!m))].sort();
  const monthDues = months.map((month) => ({
    month,
    cents: claims
      .filter((c) => counts(c) && c.date?.slice(0, 7) === month && grades.has(c.personId))
      .reduce((sum, c) => sum + (claimDueCents(c, rates, grades.get(c.personId) ?? [], floor, lateTerms) ?? 0n), 0n),
  }));
  // The claims that count in the claimed-total: a hold does not take a claim out of it.
  const claimedOnes = claimedClaims(allClaims, people, today);
  return { claims, claimedClaims: claimedOnes, tagDues, monthDues, dueCents, settledCents, openCents, agedCents, overdueCount: late.count, overdueCents };
}

/** Whether the two names are the same as names are compared: trimmed, ignoring case. */
function sameName(a: string, b: string): boolean {
  return nameKey(a) === nameKey(b);
}

/** A name as names are compared: trimmed, case ignored. */
export function nameKey(name: string): string {
  return name.trim().toLowerCase();
}

/** How many distinct people there are among the given ones (each given as their name and
 *  aliases): people whose names or aliases match, as names are compared, are one person (and so,
 *  in turn, is anyone matching either of them). */
export function distinctPeople(people: string[][]): number {
  const parent = people.map((_, i) => i);
  const find = (i: number): number => (parent[i] === i ? i : (parent[i] = find(parent[i])));
  const byKey = new Map<string, number>();
  people.forEach((names, i) => {
    for (const n of names) {
      const k = nameKey(n);
      if (k === '') continue;
      const j = byKey.get(k);
      if (j === undefined) byKey.set(k, i);
      else parent[find(i)] = find(j);
    }
  });
  return new Set(people.map((_, i) => find(i))).size;
}

/** The person on the sheet who has the user's name (by their name, or else one of their aliases);
 *  undefined when there is none. */
export function findMe(people: Person[], user: string): Person | undefined {
  if (user.trim() === '') return undefined;
  return people.find((p) => sameName(p.name, user))
    ?? people.find((p) => (p.aliases ?? []).some((a) => sameName(a, user)));
}

/** The signed-in user's own figures: the due-total (undefined: n/a) and overdue-total of the person
 *  on the sheet who has the user's name (by their name, or else one of their aliases), computed as
 *  that person's row shows them; undefined when there is no such person. */
export function useMyFigures(sheetId: string, user: string) {
  const people = usePeople(sheetId).data ?? [];
  const today = useSheetToday();
  const allClaims = useClaims(sheetId).data ?? [];
  const rates = useRates(sheetId).data;
  const floor = useFloorCents(sheetId);
  const lateTerms = useLateTerms(sheetId);
  const cap = useCapCents(sheetId);
  const pools = usePools(sheetId).data ?? [];
  const me = findMe(people, user);
  if (!me) return undefined;
  const live = liveClaims(allClaims.filter((c) => c.personId === me.id), [me], today);
  const moves = shareMovesOf(liveClaims(allClaims, people, today), people, rates, floor, lateTerms);
  const dueCents = cappedCents(personDueCents(live, rates, me.grades, today, floor, lateTerms, moves.get(me.id)), cap, personCutCents(pools, me.id), live);
  const overdueCents = overdue(live, lateTerms, () => me.grades, (c) => claimDueCents(c, rates, me.grades, floor, lateTerms)).cents;
  return { dueCents, overdueCents };
}
