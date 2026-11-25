import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { claimDue } from '../claims/figure';
import type { Late } from '../claims/figure';
import type { Claim } from '../claims/useClaims';
import { counts, peopleById } from '../claims/useClaims';
import type { Person } from '../people/usePeople';
import type { Rate } from '../rates/useRates';
import { showHundredths } from '../rates/useRates';

/**
 * One of the sheet's periods: a name and a from and to date (yyyy-mm-dd), both inclusive. A closed
 * period keeps the due-total fixed when it was closed (`closedTotal`, a two-decimal string).
 */
export type Period = { id: number; name: string; from: string; to: string; closed: boolean; closedTotal: string | null };

export const periodsKey = (sheetId: string) => ['sheet', sheetId, 'periods'] as const;

/** The sheet's periods, earliest first. */
export function usePeriods(sheetId: string) {
  return useQuery({
    queryKey: periodsKey(sheetId),
    queryFn: () => getJson<Period[]>(`/api/sheets/${encodeURIComponent(sheetId)}/periods`),
  });
}

/** The period whose dates contain the date (yyyy-mm-dd), or undefined when none does. */
export function periodOf(periods: Period[] | undefined, date: string): Period | undefined {
  return periods?.find((p) => p.from <= date && date <= p.to);
}

/**
 * A period's due-total, as shown: the total fixed when it was closed, else the figures (late
 * charge included) of the claims that count whose date falls in it, as their people's due-totals
 * add them.
 */
export function periodDueTotal(period: Period, claims: Claim[], people: Person[], rates: Rate[] | undefined,
                               floor: bigint, late: Late): string {
  if (period.closed && period.closedTotal !== null) return period.closedTotal;
  const byId = peopleById(people);
  const total = claims
    .filter((c) => counts(c, byId.get(c.personId)) && period.from <= c.date && c.date <= period.to)
    .reduce((sum, c) => {
      const person = people.find((x) => x.id === c.personId);
      const figure = person ? claimDue(c, person, rates, floor, late) : undefined;
      return figure === undefined ? sum : sum + figure;
    }, 0n);
  return showHundredths(total);
}
