import type { Person } from '../people/usePeople';
import { gradeOn } from '../people/usePeople';
import type { Rate } from '../rates/useRates';
import { rateOn } from '../rates/useRates';
import type { FloorOn, Late } from './figure';
import { claimDue } from './figure';
import type { Claim } from './useClaims';
import { counts, fixedFigure } from './useClaims';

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
 * count, each with its late charge on top while OPEN or PENDING and overdue (a settled claim's frozen figure, else (unless PENDING) the figure its person's last statement bound it to, else its rate figure at the rate in force on its date, the floor applied last; a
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
