import type { Person } from '../people/usePeople';
import type { Rate } from '../rates/useRates';
import { rateOn } from '../rates/useRates';
import type { Late } from './figure';
import { claimDue } from './figure';
import type { Claim } from './useClaims';
import { counts, fixedFigure } from './useClaims';

/**
 * A person's due-total in hundredths: the sum of the already-rounded figures of the claims that
 * count, each with its late charge on top while OPEN and overdue (a settled claim's frozen figure, else the figure its person's last statement bound it to, else its live due at the rate in force on its date, at least the floor; a
 * claim with neither adds nothing). Undefined ("n/a") when the grade has no rate today and no
 * settled claim keeps a figure.
 */
export function dueTotalOf(person: Person, claims: Claim[], rates: Rate[] | undefined, today: string | undefined,
                    floor: bigint, charges: Late): bigint | undefined {
  const counting = claims.filter((c) => c.personId === person.id && counts(c, person.held));
  if (rateOn(rates, person.grade, today) === undefined && !counting.some((c) => fixedFigure(c) !== null)) {
    return undefined;
  }
  return counting.reduce((sum, c) => sum + (claimDue(c, person.grade, rates, floor, charges) ?? 0n), 0n);
}
