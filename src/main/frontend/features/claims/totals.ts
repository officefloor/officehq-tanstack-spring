import { liveClaims, usePeople } from '../people/people';
import { useRates } from '../rates/rates';
import { useSheetToday } from '../sheet/sheet';
import { useCapCents, useFloorCents, useLateTerms } from '../settings/settings';
import { cappedCents, claimDueCents, overdue, personDueCents, useClaims } from './claims';
import type { Claim } from './claims';

/** Every claim status, in the order shown. */
export const STATUSES = ['DRAFT', 'OPEN', 'PENDING', 'SETTLED', 'VOID'] as const;

/** How many of the given claims have each status. */
export function statusCounts(claims: Claim[]): Record<(typeof STATUSES)[number], number> {
  const counts = Object.fromEntries(STATUSES.map((s) => [s, 0])) as Record<(typeof STATUSES)[number], number>;
  for (const c of claims) {
    if (c.status in counts) counts[c.status as (typeof STATUSES)[number]] += 1;
  }
  return counts;
}

// The sheet's totals: everyone's due-total added up (a person whose due-total is n/a is skipped),
// and the overdue claims that count across everyone. One computation, shared by every panel that
// shows them, so they always agree.
export function useSheetTotals(sheetId: string) {
  const people = usePeople(sheetId).data ?? [];
  // A held person's OPEN claims count in no total.
  const claims = liveClaims(useClaims(sheetId).data ?? [], people);
  const rates = useRates(sheetId).data;
  const floor = useFloorCents(sheetId);
  const today = useSheetToday();
  const lateTerms = useLateTerms(sheetId);
  const cap = useCapCents(sheetId);
  const dueCents = people.reduce((sum, p) => {
    const due = cappedCents(personDueCents(claims.filter((c) => c.personId === p.id), rates, p.grades, today, floor, lateTerms), cap);
    return due === undefined ? sum : sum + due;
  }, 0n);
  const grades = new Map(people.map((p) => [p.id, p.grades]));
  const late = overdue(claims.filter((c) => grades.has(c.personId)), today,
    (c) => claimDueCents(c, rates, grades.get(c.personId) ?? [], floor, lateTerms));
  return { claims, dueCents, overdueCount: late.count, overdueCents: late.cents };
}
