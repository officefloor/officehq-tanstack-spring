import { countsLive, holdsOf, formatCents, isBound, isCorrection, isOpen, tagList, toCents } from '../claims/claimsQuery';
import type { Claim } from '../claims/claimsQuery';
import type { Late } from '../claims/overdue';
import { gradeOn, personTagList } from '../people/peopleQuery';
import type { Person } from '../people/peopleQuery';
import { claimDue, NA, rateFor, claimRate } from './ratesQuery';
import { capOn, halfUp } from '../claims/overdue';
import type { Rate } from './ratesQuery';

/**
 * A person's due-total: the sum of their counting claims' figures as each claim shows it (a settled
 * claim's frozen figure, else a stated claim's bound figure, else live at the grade's rate on the
 * claim's date), skipping n/a; 0.00 with nothing that counts. When the grade has no rate on the
 * sheet's today it is n/a, unless a settled or stated claim, one priced at another grade, or one dated by today (priced at a rate since ended) keeps a figure: then it is the sum of
 * the figures there are. The floor in force on a claim's date is applied to its figure first, and an OPEN, overdue claim's late charge is worked out on that floored figure and added. Their open (OPEN or PENDING) claims dated within one of their holds count for nothing, unless a statement binds them.
 * Given the sheet's people, a claim shared with others counts its due less the holders' parts for its
 * own person, and each holder's part for them: the amount times their share / 100 times their own grade's
 * rate on the claim's date / 100, rounded like the claim (0.00 with no rate); a settled claim keeps its
 * parts frozen (its settled due times the share / 100, rounded half to even).
 * It is at most the sheet's cap less the person's cut total, not below 0.00 (when there is a cap); n/a is not capped.
 */
export function dueTotal(person: Person, claims: Claim[], rates: Rate[], today: string, floor: string, late: Late,
  people?: Person[]): string {
  return capped(sumOfFigures(person, claims, rates, today, floor, late, people), capFor(person, claims, today, late, people), late.cuts?.get(person.id) ?? 0).total;
}

/** A person's excess: by how much the sum of their figures is above the sheet's cap less their cut
 *  total (not below 0.00); 0.00 when it
 *  is not (or there is no cap, or their due-total is n/a). */
export function excess(person: Person, claims: Claim[], rates: Rate[], today: string, floor: string, late: Late,
  people?: Person[]): string {
  return capped(sumOfFigures(person, claims, rates, today, floor, late, people), capFor(person, claims, today, late, people), late.cuts?.get(person.id) ?? 0).excess;
}

/** A person's cap: the one in force on the date of their latest counting claim (the sheet's today with none). */
function capFor(person: Person, claims: Claim[], today: string, late: Late, people?: Person[]): string | null {
  const held = holdsOf(people ?? [person]);
  let latest: string | undefined;
  for (const c of claims) {
    if (c.personId !== person.id || !countsLive(c, held, today)) continue;
    if (latest === undefined || c.date > latest) latest = c.date;
  }
  return capOn(late, latest ?? today);
}

/** A sum of figures held to the cap (null/absent: none) less the person's cut total (cents), not
 *  below 0: the capped total, and the excess above it. n/a is not capped. */
function capped(sum: string, cap: string | null | undefined, cutCents: number): { total: string; excess: string } {
  if (sum === NA || !cap) return { total: sum, excess: '0.00' };
  const s = toCents(sum);
  const c = Math.max(0, toCents(cap) - cutCents);
  return s > c ? { total: formatCents(c), excess: formatCents(s - c) } : { total: sum, excess: '0.00' };
}

/** Integer division rounded half to even (d > 0). */
function divHalfEven(n: number, d: number): number {
  const q = Math.floor(n / d);
  const r = n - q * d;
  if (2 * r > d || (2 * r === d && q % 2 !== 0)) return q + 1;
  return q;
}

/** A holder's part of a due (cents): the due times their share divided by 100, rounded half to even. */
export function shareOf(dueCents: number, share: string): number {
  return divHalfEven(dueCents * toCents(share), 10000);
}

/**
 * A holder's part of a live (unsettled) claim (cents): the claim's amount times their share / 100,
 * times the rate of the holder's own grade in force on the claim's date / 100, rounded like the
 * claim; 0 when their grade has no rate.
 */
export function holderPart(claim: Claim, holder: Person, share: string, rates: Rate[], late: Late): number {
  const pct = claimRate(rates, gradeOn(holder, claim.date), claim);
  if (pct === undefined) return 0;
  const signed = BigInt(toCents(claim.amount)) * BigInt(toCents(share)) * BigInt(toCents(pct));
  const abs = signed < 0n ? -signed : signed;
  const d = 100000000n;
  const q = abs / d;
  const r = abs % d;
  const up = halfUp(claim, late);
  const rounded = Number(2n * r > d || (2n * r === d && (up || q % 2n === 1n)) ? q + 1n : q);
  return signed < 0n ? -rounded : rounded;
}

/** A holder's part of a claim (cents): of a settled claim, frozen as its settled due times their
 *  share / 100; else worked out at their own grade's rate (see {@link holderPart}). */
function partOf(claim: Claim, wholeCents: number, holder: Person, share: string, rates: Rate[], late: Late): number {
  if (claim.status === 'SETTLED' && claim.settledDue !== null) return shareOf(wholeCents, share);
  return holderPart(claim, holder, share, rates, late);
}

/** A figure a person takes: of one of their own claims, its due less the parts of those holding a
 *  share of it; of a claim shared with them, their part. */
type Taken = { claim: Claim; cents: number; own: boolean; priced?: boolean };

/**
 * The counting figures (cents, skipping n/a) a person takes: their own claims' (less the parts of
 * the claim's holders), and — given the sheet's people — their part of each claim shared with them.
 * Without the sheet's people, shares are left out (each claim counts whole for its own person).
 */
function takenFigures(person: Person, claims: Claim[], rates: Rate[], today: string, floor: string, late: Late,
  people?: Person[]): Taken[] {
  const held = holdsOf(people ?? [person]);
  const byId = new Map((people ?? [person]).map((p) => [p.id, p]));
  const out: Taken[] = [];
  for (const c of claims) {
    const own = c.personId === person.id;
    const mine = people ? (c.shares ?? []).find((s) => s.personId === person.id) : undefined;
    if (!own && !mine) continue;
    const owner = own ? person : byId.get(c.personId);
    if (!owner || !countsLive(c, held, today)) continue;
    const d = claimDue(c, claimRate(rates, gradeOn(owner, c.date), c), floor, late);
    if (d === NA) continue;
    const whole = toCents(d);
    if (own) {
      let rest = whole;
      if (people) for (const s of c.shares ?? []) {
        const holder = byId.get(s.personId);
        if (holder) rest -= partOf(c, whole, holder, s.share, rates, late);
      }
      out.push({ claim: c, cents: rest, own: true });
    } else if (mine) {
      // a part priced at no rate (their grade has none on the claim's date) is no figure they keep
      const priced = (c.status === 'SETTLED' && c.settledDue !== null)
        || claimRate(rates, gradeOn(person, c.date), c) !== undefined;
      out.push({ claim: c, cents: partOf(c, whole, person, mine.share, rates, late), own: false, priced });
    }
  }
  return out;
}

/** The sum of a person's figures, before the cap (see {@link dueTotal}). */
function sumOfFigures(person: Person, claims: Claim[], rates: Rate[], today: string, floor: string, late: Late,
  people?: Person[]): string {
  let cents = 0;
  let keptSettled = false;
  for (const { claim: c, cents: f, own, priced } of takenFigures(person, claims, rates, today, floor, late, people)) {
    cents += f;
    // a part of a claim shared with them is kept when priced at a rate; so is a settled or stated figure, one priced at a grade other than today's
    if (!own ? priced : ((c.status === 'SETTLED' && c.settledDue !== null) || isBound(c) || gradeOn(person, c.date) !== gradeOn(person, today)
      // so is one priced at a rate in force on its date, though none is today (it has ended)
      || c.date <= today)) {
      keptSettled = true;
    }
  }
  if (rateFor(rates, gradeOn(person, today), today) === undefined && !keptSettled) return NA;
  return formatCents(cents);
}

/** A person's settled-total and open-total: the figures (as their due-total takes them, before the
 *  cap, skipping n/a — given the sheet's people, their parts of shared claims too) of their counting
 *  SETTLED claims, and of their counting OPEN and PENDING claims. The two add up to the untrimmed,
 *  uncapped sum of their figures; 0.00 with none. */
export function splitDue(person: Person, claims: Claim[], rates: Rate[], today: string, floor: string, late: Late,
  skipCorrections = false, people?: Person[]): { settled: number; open: number } {
  let settled = 0;
  let open = 0;
  for (const { claim: c, cents } of takenFigures(person, claims, rates, today, floor, late, people)) {
    if (skipCorrections && isCorrection(c)) continue;
    if (c.status === 'SETTLED') settled += cents;
    else if (isOpen(c)) open += cents;
  }
  return { settled, open };
}

/** A sheet total in cents from each person's figure: with three or more figures, the single
 *  highest and the single lowest are left out. */
export function trimmedSum(figures: number[]): number {
  const sum = figures.reduce((a, b) => a + b, 0);
  if (figures.length < 3) return sum;
  return sum - Math.max(...figures) - Math.min(...figures);
}

/** A person's open-claim due split by age: the figures (as their due-total takes them, skipping
 *  n/a) of their counting OPEN and PENDING claims, by the days from the claim's date to the
 *  sheet's today — 0 to 30, 31 to 60, and 61 or more; a claim dated after today counts as 0 to 30. */
export function agedDue(person: Person, claims: Claim[], rates: Rate[], today: string, floor: string, late: Late):
  { d0to30: string; d31to60: string; d61: string } {
  const held = holdsOf([person]);
  const buckets = [0, 0, 0];
  for (const c of claims) {
    if (c.personId !== person.id || !isOpen(c) || !countsLive(c, held, today)) continue;
    const d = claimDue(c, claimRate(rates, gradeOn(person, c.date), c), floor, late);
    if (d === NA) continue;
    const age = ageInDays(c.date, today);
    buckets[age <= 30 ? 0 : age <= 60 ? 1 : 2] += toCents(d);
  }
  return { d0to30: formatCents(buckets[0]), d31to60: formatCents(buckets[1]), d61: formatCents(buckets[2]) };
}

/** Whole days from one date (yyyy-MM-dd) to another; negative when the first is later. */
function ageInDays(from: string, to: string): number {
  return Math.round((Date.parse(`${to}T00:00:00Z`) - Date.parse(`${from}T00:00:00Z`)) / 86_400_000);
}

/** The sheet's due per tag, for every tag used on any of its claims (sorted): the figures (as a
 *  due-total takes them, before the cap, skipping n/a) of the counting claims carrying the tag; a
 *  claim carries the tags it has and those its person has (each once), and with several counts in
 *  each. Tags used only by people are listed too. 0.00 for a tag no counting claim carries. */
export function tagDue(people: Person[], claims: Claim[], rates: Rate[], today: string, floor: string, late: Late):
  { tag: string; total: string }[] {
  const cents = new Map<string, number>();
  for (const c of claims) for (const t of tagList(c)) cents.set(t, 0);
  for (const p of people) for (const t of personTagList(p)) cents.set(t, 0);
  const held = holdsOf(people);
  const byId = new Map(people.map((p) => [p.id, p]));
  for (const c of claims) {
    const person = byId.get(c.personId);
    const tags = [...new Set([...tagList(c), ...(person ? personTagList(person) : [])])];
    if (tags.length === 0 || !person || !countsLive(c, held, today)) continue;
    const d = claimDue(c, claimRate(rates, gradeOn(person, c.date), c), floor, late);
    if (d === NA) continue;
    for (const t of tags) cents.set(t, (cents.get(t) ?? 0) + toCents(d));
  }
  return [...cents.keys()].sort().map((tag) => ({ tag, total: formatCents(cents.get(tag) ?? 0) }));
}

/** The sheet's due per calendar month (yyyy-mm), for every month any of its claims is dated in
 *  (sorted): the figures (as a due-total takes them, before the cap, skipping n/a) of the counting
 *  claims dated in that month. 0.00 for a month no counting claim is dated in. */
export function monthDue(people: Person[], claims: Claim[], rates: Rate[], today: string, floor: string, late: Late):
  { month: string; total: string }[] {
  const cents = new Map<string, number>();
  for (const c of claims) if (c.date) cents.set(c.date.slice(0, 7), 0);
  const held = holdsOf(people);
  const byId = new Map(people.map((p) => [p.id, p]));
  for (const c of claims) {
    const person = byId.get(c.personId);
    if (!c.date || !person || !countsLive(c, held, today)) continue;
    const d = claimDue(c, claimRate(rates, gradeOn(person, c.date), c), floor, late);
    if (d === NA) continue;
    const m = c.date.slice(0, 7);
    cents.set(m, (cents.get(m) ?? 0) + toCents(d));
  }
  return [...cents.keys()].sort().map((month) => ({ month, total: formatCents(cents.get(month) ?? 0) }));
}
