import type { Person } from '../people/usePeople';
import { gradeOn } from '../people/usePeople';
import type { Rate } from '../rates/useRates';
import { dueOf, hundredths, rateForClaim, rateOn } from '../rates/useRates';
import type { FloorOn, Late } from './figure';
import { claimDue, halfOf } from './figure';
import type { Claim } from './useClaims';
import { counts, fixedFigure, isCorrection, isOpen } from './useClaims';

/**
 * A holder's part (hundredths) of a settled claim's frozen due (hundredths): the due times their share
 * (a percent, two decimals) divided by 100, rounded half to even.
 */
export function partOf(due: bigint, share: string): bigint {
  return dueOf(due, hundredths(share), 'even');
}

/**
 * A holder's part (hundredths) of a shared claim: a SETTLED claim keeps its parts frozen ({@link partOf}
 * its settled due); otherwise the claim's amount times the share divided by 100, times the rate of the
 * holder's own grade in force on the claim's date divided by 100, rounded like the claim. Undefined
 * (a part of 0.00) when the holder's grade has no rate then.
 */
export function holderPart(claim: Claim, share: string, holder: Person | undefined, rates: Rate[] | undefined,
                           due: bigint, charges: Late): bigint | undefined {
  if (claim.status === 'SETTLED') return partOf(due, share);
  if (holder === undefined) return undefined;
  const pct = rateForClaim(rates, gradeOn(holder, claim.date), claim.date, claim.addedSeq);
  if (pct === undefined) return undefined;
  // amount × share × rate, each in hundredths: 10^8 of the product is one hundredth.
  const exact = hundredths(claim.amount) * hundredths(share) * hundredths(pct);
  const neg = exact < 0n;
  const abs = neg ? -exact : exact;
  let rounded = abs / 100_000_000n;
  const rest = abs % 100_000_000n;
  const half = halfOf(claim.roundsOn, charges);
  if (rest > 50_000_000n || (rest === 50_000_000n && (half === 'up' || rounded % 2n === 1n))) rounded += 1n;
  return neg ? -rounded : rounded;
}

/**
 * What shared claims move in a person's figures: for each claim of theirs that counts and has a due,
 * minus its holders' parts ({@link holderPart}); for each claim of someone else's that counts (for its
 * own person) and that they hold a share of, plus their part. Each with the claim it comes from.
 */
export function sharedParts(person: Person, claims: Claim[], people: Person[], rates: Rate[] | undefined,
                            today: string | undefined, floor: FloorOn, charges: Late): { claim: Claim; part: bigint }[] {
  const out: { claim: Claim; part: bigint }[] = [];
  for (const c of claims) {
    const shares = c.shares ?? [];
    if (shares.length === 0) continue;
    const mine = c.personId === person.id;
    const held = shares.find((s) => s.personId === person.id);
    if (!mine && held === undefined) continue;
    const owner = mine ? person : people.find((p) => p.id === c.personId);
    if (owner === undefined || !counts(c, owner, today)) continue;
    const due = claimDue(c, owner, rates, floor, charges);
    if (due === undefined) continue;
    const partFor = (s: { personId: number; share: string }) =>
      holderPart(c, s.share, people.find((p) => p.id === s.personId), rates, due, charges);
    if (mine) {
      const given = shares.map(partFor).filter((p): p is bigint => p !== undefined);
      if (given.length > 0) out.push({ claim: c, part: -given.reduce((sum, p) => sum + p, 0n) });
    } else if (held !== undefined) {
      const part = partFor(held);
      if (part !== undefined) out.push({ claim: c, part });
    }
  }
  return out;
}

/**
 * What a person's due-total is held to, in hundredths: the cap (`charges.cap`) in force on the date of
 * their latest claim that counts (none: the sheet's today) less their cut total (`charges.cutOf`), not
 * below 0; undefined when there is no cap then.
 */
function allowanceOf(person: Person, claims: Claim[], charges: Late): bigint | undefined {
  let latest: string | undefined;
  for (const c of claims) {
    if (c.personId === person.id && counts(c, person, charges.today) && (latest === undefined || c.date > latest)) latest = c.date;
  }
  const cap = charges.cap?.(latest ?? charges.today);
  if (cap === undefined) return undefined;
  const left = cap - (charges.cutOf?.(person.id) ?? 0n);
  return left < 0n ? 0n : left;
}

/**
 * A person's due-total in hundredths, as shown and added up: their figures' sum ({@link sumOfFigures})
 * held to the sheet's cap less their cut total ({@link allowanceOf}) when a cap is set. Undefined ("n/a") is not capped.
 */
export function dueTotalOf(person: Person, claims: Claim[], rates: Rate[] | undefined, today: string | undefined,
                           floor: FloorOn, charges: Late, people: Person[]): bigint | undefined {
  const sum = sumOfFigures(person, claims, rates, today, floor, charges, people);
  const allowed = allowanceOf(person, claims, charges);
  return sum === undefined || allowed === undefined || sum <= allowed ? sum : allowed;
}

/**
 * How far a person's figures' sum is above what the cap leaves them (the cap less their cut total, not
 * below 0), in hundredths; 0 when not above it, no cap, or n/a.
 */
export function excessOf(person: Person, claims: Claim[], rates: Rate[] | undefined, today: string | undefined,
                         floor: FloorOn, charges: Late, people: Person[]): bigint {
  const sum = sumOfFigures(person, claims, rates, today, floor, charges, people);
  const allowed = allowanceOf(person, claims, charges);
  return sum === undefined || allowed === undefined || sum <= allowed ? 0n : sum - allowed;
}

/**
 * The sum of a person's figures in hundredths, before the cap: the sum of the already-rounded figures of the claims that
 * count, each with its late charge on top while OPEN or PENDING and overdue (a settled claim's frozen figure, else the figure its person's last statement bound it to, else its rate figure at the rate in force on its date, floored before its late charge; a
 * claim with neither adds nothing). Undefined ("n/a") when the grade in force today has no rate
 * today and no counting claim has a figure.
 */
function sumOfFigures(person: Person, claims: Claim[], rates: Rate[] | undefined, today: string | undefined,
                      floor: FloorOn, charges: Late, people: Person[]): bigint | undefined {
  const counting = claims.filter((c) => c.personId === person.id && counts(c, person, today));
  const dues = counting.map((c) => claimDue(c, person, rates, floor, charges));
  const parts = sharedParts(person, claims, people, rates, today, floor, charges);
  if (rateOn(rates, gradeOn(person, today), today) === undefined && !counting.some((c) => fixedFigure(c) !== null)
      && dues.every((d) => d === undefined) && parts.length === 0) {
    return undefined;
  }
  return dues.reduce<bigint>((sum, d) => sum + (d ?? 0n), 0n) + parts.reduce((sum, p) => sum + p.part, 0n);
}

/** A person's age buckets (hundredths): the due of their OPEN and PENDING claims that count, by days from the claim's date to today. */
export type AgedDue = { d0to30: bigint; d31to60: bigint; d61: bigint };

/**
 * Splits the due ({@link claimDue}) of a person's OPEN and PENDING claims that count by the claim's age on the sheet's
 * today: 0 to 30 days, 31 to 60, 61 or more. A claim dated after today (or with no today) is 0 to 30. Not capped.
 */
export function agedDueOf(person: Person, claims: Claim[], rates: Rate[] | undefined, today: string | undefined,
                          floor: FloorOn, charges: Late): AgedDue {
  const aged: AgedDue = { d0to30: 0n, d31to60: 0n, d61: 0n };
  for (const c of claims) {
    if (c.personId !== person.id || !isOpen(c) || !counts(c, person, today)) continue;
    const due = claimDue(c, person, rates, floor, charges) ?? 0n;
    const age = today === undefined ? 0
      : Math.round((Date.parse(`${today}T00:00:00Z`) - Date.parse(`${c.date}T00:00:00Z`)) / 86_400_000);
    if (age <= 30) aged.d0to30 += due;
    else if (age <= 60) aged.d31to60 += due;
    else aged.d61 += due;
  }
  return aged;
}

/**
 * A person's settled-total and open-total, in hundredths, and their scored figures (the settled figures less
 * corrections, which the score counts). Not capped, not trimmed.
 */
export type SplitDue = { settled: bigint; open: bigint; scored: bigint };

/**
 * Splits a person's untrimmed due-total before the cap: the due ({@link claimDue}) of their SETTLED claims that count
 * (at their frozen figures, corrections included) and of their OPEN and PENDING claims that count (late charge
 * included; a deferred or retired-and-excluded claim is left out, as from the due-total). The two add up
 * to the sum of the person's figures; a shared claim's parts ({@link sharedParts}) count in them as the claim's status.
 */
export function splitDueOf(person: Person, claims: Claim[], rates: Rate[] | undefined, today: string | undefined,
                           floor: FloorOn, charges: Late, people: Person[]): SplitDue {
  const split: SplitDue = { settled: 0n, open: 0n, scored: 0n };
  for (const c of claims) {
    if (c.personId !== person.id || !counts(c, person, today)) continue;
    const due = claimDue(c, person, rates, floor, charges) ?? 0n;
    if (c.status === 'SETTLED') {
      split.settled += due;
      if (!isCorrection(c)) split.scored += due; // the score leaves out corrections
    } else split.open += due;
  }
  // A shared claim's parts move between its own person and its holders, settled or open as the claim is.
  for (const { claim, part } of sharedParts(person, claims, people, rates, today, floor, charges)) {
    if (claim.status === 'SETTLED') split.settled += part;
    else split.open += part;
  }
  return split;
}
