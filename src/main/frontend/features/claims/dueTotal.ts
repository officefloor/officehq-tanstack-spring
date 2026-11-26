import type { Person } from '../people/usePeople';
import { gradeOn } from '../people/usePeople';
import type { Rate } from '../rates/useRates';
import { rateOn } from '../rates/useRates';
import type { FloorOn, Late } from './figure';
import { claimDue } from './figure';
import type { Claim } from './useClaims';
import { counts, fixedFigure, isCorrection, isOpen } from './useClaims';

/**
 * A person's due-total in hundredths, as shown and added up: their figures' sum ({@link sumOfFigures})
 * held to the sheet's cap (`charges.cap`) when one is set. Undefined ("n/a") is not capped.
 */
export function dueTotalOf(person: Person, claims: Claim[], rates: Rate[] | undefined, today: string | undefined,
                           floor: FloorOn, charges: Late): bigint | undefined {
  const sum = sumOfFigures(person, claims, rates, today, floor, charges);
  return sum === undefined || charges.cap === undefined || sum <= charges.cap ? sum : charges.cap;
}

/** How far a person's figures' sum is above the sheet's cap, in hundredths; 0 when not above it, no cap, or n/a. */
export function excessOf(person: Person, claims: Claim[], rates: Rate[] | undefined, today: string | undefined,
                         floor: FloorOn, charges: Late): bigint {
  const sum = sumOfFigures(person, claims, rates, today, floor, charges);
  return sum === undefined || charges.cap === undefined || sum <= charges.cap ? 0n : sum - charges.cap;
}

/**
 * The sum of a person's figures in hundredths, before the cap: the sum of the already-rounded figures of the claims that
 * count, each with its late charge on top while OPEN or PENDING and overdue (a settled claim's frozen figure, else the figure its person's last statement bound it to, else its rate figure at the rate in force on its date, floored before its late charge; a
 * claim with neither adds nothing). Undefined ("n/a") when the grade in force today has no rate
 * today and no counting claim has a figure.
 */
function sumOfFigures(person: Person, claims: Claim[], rates: Rate[] | undefined, today: string | undefined,
                      floor: FloorOn, charges: Late): bigint | undefined {
  const counting = claims.filter((c) => c.personId === person.id && counts(c, person, today));
  const dues = counting.map((c) => claimDue(c, person, rates, floor, charges));
  if (rateOn(rates, gradeOn(person, today), today) === undefined && !counting.some((c) => fixedFigure(c) !== null)
      && dues.every((d) => d === undefined)) {
    return undefined;
  }
  return dues.reduce<bigint>((sum, d) => sum + (d ?? 0n), 0n);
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
 * to the sum of the person's figures.
 */
export function splitDueOf(person: Person, claims: Claim[], rates: Rate[] | undefined, today: string | undefined,
                           floor: FloorOn, charges: Late): SplitDue {
  const split: SplitDue = { settled: 0n, open: 0n, scored: 0n };
  for (const c of claims) {
    if (c.personId !== person.id || !counts(c, person, today)) continue;
    const due = claimDue(c, person, rates, floor, charges) ?? 0n;
    if (c.status === 'SETTLED') {
      split.settled += due;
      if (!isCorrection(c)) split.scored += due; // the score leaves out corrections
    } else split.open += due;
  }
  return split;
}
