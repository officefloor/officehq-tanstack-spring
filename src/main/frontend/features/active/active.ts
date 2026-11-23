import { countsFor, isOpen } from '../claims/claims';
import type { Claim } from '../claims/claims';
import type { Person } from '../people/people';
import { addDays } from '../terms/terms';

/** How many days back from the sheet's today (inclusive of today) a claim keeps its person active. */
export const ACTIVE_DAYS = 30;

/**
 * Whether a person is active on the sheet's today: they have an open (OPEN or PENDING) claim that
 * counts in their live totals, dated within the 30 days up to and including today.
 */
export function isActive(person: Person, claims: readonly Claim[], today: string): boolean {
  if (!today) return false;
  const since = addDays(today, -(ACTIVE_DAYS - 1));
  return claims.some(
    (c) => c.personId === person.id && isOpen(c) && countsFor(c, person) && c.date >= since && c.date <= today,
  );
}
