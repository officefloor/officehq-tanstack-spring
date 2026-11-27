import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { gradeOn, holdsOf, type PersonView } from '../people/usePeople';
import { counts, countsAsOf, statusAsOf, type ClaimView } from '../claims/useClaims';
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
  /** Each person's carried figure fixed when it was closed (by person id; missing: 0.00), null while open. */
  personCarried: Record<string, string> | null;
  /** Soft-closed: its figures are fixed as for a closed period, but `closed` is false (its claims can still change). */
  soft: boolean;
  /** The fiscal year (FY<yyyy>) its from-date falls in, by the sheet's fiscal start month. */
  fy: string;
  /** The most OPEN or PENDING claims a person may have in it; null for no cap. */
  cap: number | null;
  /** Each person's opening balance for it (by person id; missing: none), counted into their carried figure. */
  openings: Record<string, string> | null;
  /** Locked by a steward: it cannot be reopened until unlocked. */
  locked: boolean;
  /** Every pool member's cut fixed when it was closed or soft-closed (keyed `<poolId>:<personId>` or
   *  `<poolId>:pool:<name>`; missing: no cut then), null while open. */
  poolCuts: Record<string, string> | null;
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
 * How many claims belong to a period (a claim belongs to the period of its due-by), leaving out
 * those whose status now is VOID or DELETED.
 */
export function periodClaimsCount(p: PeriodView, claims: ClaimView[] | undefined): number {
  return (claims ?? []).filter(
    (c) => c.status !== 'VOID' && c.status !== 'DELETED' && c.dueBy >= p.from && c.dueBy <= p.to,
  ).length;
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

/**
 * A person's carried figure for a period: the due (as shown now) of their claims that count (see countsAsOf) which
 * belong to a period ending before this one starts (a claim belongs to the period of its due-by) and were still OPEN
 * or PENDING at the end of this period's last day by their status log, added up, skipping those with none (n/a);
 * plus their opening balance for it (see `openings`); 0.00 when nothing is carried. For a closed (or soft-closed) period, the one fixed when it was closed (0.00 for a
 * person added since).
 */
export function personPeriodCarried(
  p: PeriodView,
  periods: PeriodView[] | undefined,
  person: PersonView,
  claims: ClaimView[] | undefined,
  rates: RateView[] | undefined,
  floor: string | undefined,
  late: Late | undefined,
): string {
  if ((p.closed || p.soft) && p.personCarried) return p.personCarried[String(person.id)] ?? '0.00';
  const holds = holdsOf([person]);
  const dues: string[] = [];
  for (const c of claims ?? []) {
    if (c.personId !== person.id) continue;
    const home = periodOf(periods, c.dueBy);
    if (!home || home.to >= p.from) continue;
    const status = statusAsOf(c, p.to);
    if ((status !== 'OPEN' && status !== 'PENDING') || !countsAsOf(c, p.to, holds)) continue;
    dues.push(claimDue(c, rates, gradeOn(person, c.date), floor, late));
  }
  const opening = p.openings?.[String(person.id)];
  if (opening) dues.push(opening);
  return sumSkippingNa(dues);
}
