import type { Person } from '../people/usePeople';
import type { Claim } from '../claims/useClaims';
import { counts, isOpen } from '../claims/useClaims';

/** How many days, up to and including the sheet's today, a claim keeps its person active. */
export const ACTIVE_DAYS = 30;

/** The first day (yyyy-mm-dd) of the active window ending on `today`. */
function windowStart(today: string): string {
  const d = new Date(`${today}T00:00:00Z`);
  d.setUTCDate(d.getUTCDate() - (ACTIVE_DAYS - 1));
  return d.toISOString().slice(0, 10);
}

/**
 * Whether the person is active: they have an OPEN or PENDING claim that counts, dated within the
 * {@link ACTIVE_DAYS} days up to and including the sheet's today.
 */
export function isActive(person: Person, claims: Claim[], today: string | undefined): boolean {
  if (today === undefined) return false;
  const from = windowStart(today);
  return claims.some(
    (c) => c.personId === person.id && isOpen(c) && counts(c, person, today) && c.date >= from && c.date <= today,
  );
}
