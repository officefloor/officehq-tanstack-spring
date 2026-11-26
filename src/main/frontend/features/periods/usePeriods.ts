import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { gradeOn, holdsOf, type PersonView } from '../people/usePeople';
import { counts, countsAsOf, type ClaimView } from '../claims/useClaims';
import { claimDue, sumSkippingNa, type Late, type RateView } from '../rates/useRates';

/**
 * A period as the store holds it: a name unique on the sheet, and inclusive from and to dates
 * (YYYY-MM-DD). A closed period carries the due-total fixed when it was closed, and each person's
 * due-total for it fixed then (by person id; a person missing from it shows 0.00), null while open.
 */
export type PeriodView = {
  id: number;
  name: string;
  from: string;
  to: string;
  closed: boolean;
  closedTotal: string | null;
  personTotals: Record<string, string> | null;
  /** Soft-closed: its figures are fixed as for a closed period, but `closed` is false (its claims can still change). */
  soft: boolean;
  /** The fiscal year (FY<yyyy>) its from-date falls in, by the sheet's fiscal start month. */
  fy: string;
  /** The most OPEN or PENDING claims a person may have in it; null for no cap. */
  cap: number | null;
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
 * A person's due-total for a period: for a closed (or soft-closed) period the one fixed when it was closed (0.00 for a
 * person added since), else the due (as shown now) of their claims due in it (a claim belongs to the period of its due-by) that counted by the status
 * they had at the end of its last day (see countsAsOf), added up, skipping those with none (n/a).
 */
export function personPeriodDueTotal(
  p: PeriodView,
  person: PersonView,
  people: PersonView[] | undefined,
  claims: ClaimView[] | undefined,
  rates: RateView[] | undefined,
  floor: string | undefined,
  late: Late | undefined,
): string {
  if ((p.closed || p.soft) && p.personTotals) return p.personTotals[String(person.id)] ?? '0.00';
  const holds = holdsOf([person]);
  const dues: string[] = [];
  for (const c of claims ?? []) {
    if (c.personId !== person.id || !countsAsOf(c, p.to, holds) || c.dueBy < p.from || c.dueBy > p.to) continue;
    dues.push(claimDue(c, rates, gradeOn(person, c.date), floor, late));
  }
  return sumSkippingNa(dues);
}

/** A period's due-total: the sum of every person's due-total for it (see personPeriodDueTotal). */
export function periodDueTotal(
  p: PeriodView,
  people: PersonView[] | undefined,
  claims: ClaimView[] | undefined,
  rates: RateView[] | undefined,
  floor: string | undefined,
  late: Late | undefined,
): string {
  return sumSkippingNa((people ?? []).map((person) => personPeriodDueTotal(p, person, people, claims, rates, floor, late)));
}

/**
 * A person's classic due-total for a period: for a closed (or soft-closed) period the one fixed when it was
 * closed (0.00 for a person added since), else the due (as shown now) of their claims due in it (a claim belongs
 * to the period of its due-by) that count by their status now (OPEN, PENDING and SETTLED; see counts), added up,
 * skipping those with none (n/a).
 */
export function personClassicPeriodDueTotal(
  p: PeriodView,
  person: PersonView,
  claims: ClaimView[] | undefined,
  rates: RateView[] | undefined,
  floor: string | undefined,
  late: Late | undefined,
): string {
  if ((p.closed || p.soft) && p.personTotals) return p.personTotals[String(person.id)] ?? '0.00';
  const holds = holdsOf([person]);
  const dues: string[] = [];
  for (const c of claims ?? []) {
    if (c.personId !== person.id || !counts(c, holds) || c.dueBy < p.from || c.dueBy > p.to) continue;
    dues.push(claimDue(c, rates, gradeOn(person, c.date), floor, late));
  }
  return sumSkippingNa(dues);
}

/** A period's classic due-total: the sum of every person's classic due-total for it (see personClassicPeriodDueTotal). */
export function classicPeriodDueTotal(
  p: PeriodView,
  people: PersonView[] | undefined,
  claims: ClaimView[] | undefined,
  rates: RateView[] | undefined,
  floor: string | undefined,
  late: Late | undefined,
): string {
  if ((p.closed || p.soft) && p.closedTotal !== null) return p.closedTotal;
  return sumSkippingNa((people ?? []).map((person) => personClassicPeriodDueTotal(p, person, claims, rates, floor, late)));
}
