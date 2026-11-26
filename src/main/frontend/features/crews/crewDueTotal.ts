import type { Person } from '../people/usePeople';
import type { Rate } from '../rates/useRates';
import type { FloorOn, Late } from '../claims/figure';
import type { Claim } from '../claims/useClaims';
import { dueTotalOf } from '../claims/dueTotal';
import type { Crew } from './useCrews';

/**
 * A crew's due-total in hundredths: its lead's and its members' due-totals ({@link dueTotalOf}, as each
 * person's row shows it) added up, an n/a due-total adding nothing.
 */
export function crewDueTotalOf(crew: Crew, people: Person[], claims: Claim[], rates: Rate[] | undefined,
                               today: string | undefined, floor: FloorOn, charges: Late): bigint {
  const ids = new Set([crew.lead.id, ...crew.members.map((m) => m.id)]);
  return people
    .filter((p) => ids.has(p.id))
    .reduce((sum, p) => sum + (dueTotalOf(p, claims, rates, today, floor, charges, people) ?? 0n), 0n);
}
