import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { claimDue } from '../claims/figure';
import type { FloorOn, Late } from '../claims/figure';
import type { Claim } from '../claims/useClaims';
import { counts } from '../claims/useClaims';
import type { Person } from '../people/usePeople';
import type { Rate } from '../rates/useRates';
import { hundredths, showHundredths } from '../rates/useRates';

/**
 * One of the sheet's periods: a name and a from and to date (yyyy-mm-dd), both inclusive. A closed
 * period keeps the due-total fixed when it was closed (`closedTotal`, a two-decimal string) and each
 * person's due-total for it (`personTotals`, by person id).
 */
export type Period = { id: number; name: string; from: string; to: string; closed: boolean; closedTotal: string | null;
  personTotals?: Record<string, string> };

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
 * A person's due-total for a period, in hundredths: while the period is closed, the figure fixed
 * for them when it was closed (0 for someone added since); else the figures (late charge included)
 * of their claims that count whose date falls in it.
 */
export function personPeriodDue(period: Period, person: Person, claims: Claim[], rates: Rate[] | undefined,
                                floor: FloorOn, late: Late): bigint {
  if (period.closed) {
    const fixed = period.personTotals?.[String(person.id)];
    return fixed === undefined ? 0n : hundredths(fixed);
  }
  return claims
    .filter((c) => c.personId === person.id && counts(c, person, late.today) && period.from <= c.date && c.date <= period.to)
    .reduce((sum, c) => sum + (claimDue(c, person, rates, floor, late) ?? 0n), 0n);
}

/** A period's due-total, as shown: the sum of everyone's due-total for it. */
export function periodDueTotal(period: Period, claims: Claim[], people: Person[], rates: Rate[] | undefined,
                               floor: FloorOn, late: Late): string {
  return showHundredths(people.reduce((sum, p) => sum + personPeriodDue(period, p, claims, rates, floor, late), 0n));
}
