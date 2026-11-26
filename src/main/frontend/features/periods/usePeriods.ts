import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { gradeOn, holdsOf, type PersonView } from '../people/usePeople';
import { counts, type ClaimView } from '../claims/useClaims';
import { claimDue, sumSkippingNa, type Late, type RateView } from '../rates/useRates';

/**
 * A period as the store holds it: a name unique on the sheet, and inclusive from and to dates
 * (YYYY-MM-DD). A closed period carries the due-total fixed when it was closed.
 */
export type PeriodView = {
  id: number;
  name: string;
  from: string;
  to: string;
  closed: boolean;
  closedTotal: string | null;
};

export const periodsKey = (sheetId: string) => ['sheet', sheetId, 'periods'] as const;

// The sheet's periods, by from-date. Keyed under the sheet, so re-loading the sheet re-reads them.
export function usePeriods(sheetId: string) {
  return useQuery({
    queryKey: periodsKey(sheetId),
    queryFn: () => getJson<PeriodView[]>(`/api/sheets/${encodeURIComponent(sheetId)}/periods`),
  });
}

/** The period whose dates contain the date, or undefined when none does (periods never overlap). */
export function periodOf(periods: PeriodView[] | undefined, date: string): PeriodView | undefined {
  return (periods ?? []).find((p) => p.from <= date && date <= p.to);
}

/**
 * A period's due-total: for a closed period the one fixed when it was closed, else the due of the
 * counting claims dated in it added up, skipping those with none (n/a).
 */
export function periodDueTotal(
  p: PeriodView,
  people: PersonView[] | undefined,
  claims: ClaimView[] | undefined,
  rates: RateView[] | undefined,
  floor: string | undefined,
  late: Late | undefined,
): string {
  if (p.closed && p.closedTotal !== null) return p.closedTotal;
  const holds = holdsOf(people);
  const dues: string[] = [];
  for (const person of people ?? []) {
    for (const c of claims ?? []) {
      if (c.personId !== person.id || !counts(c, holds) || c.date < p.from || c.date > p.to) continue;
      dues.push(claimDue(c, rates, gradeOn(person, c.date), floor, late));
    }
  }
  return sumSkippingNa(dues);
}
