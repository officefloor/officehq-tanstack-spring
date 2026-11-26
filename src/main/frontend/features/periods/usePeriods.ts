import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { claimDue } from '../claims/figure';
import type { FloorOn, Late } from '../claims/figure';
import type { Claim, ClaimStatus } from '../claims/useClaims';
import { counts, isOpen } from '../claims/useClaims';
import type { Person } from '../people/usePeople';
import type { Rate } from '../rates/useRates';
import { hundredths, showHundredths } from '../rates/useRates';

/**
 * One of the sheet's periods: a name and a from and to date (yyyy-mm-dd), both inclusive. A closed
 * period keeps the due-total fixed when it was closed (`closedTotal`, a two-decimal string) and each
 * person's due-total for it (`personTotals`, by person id). A soft-closed period (`softClosed`) keeps
 * them fixed the same way, while claims dated in it can still be added and changed. `cap`, when set,
 * is the most open (OPEN or PENDING) claims a person may have in it. `personCarried` is each
 * person's carried figure for it (by person id), fixed when it was closed or soft-closed;
 * `personOpening` each person's opening balance for it (by person id), pasted in. `locked`: a
 * steward has locked it, so it cannot be reopened. `poolCuts` is each pool member's cut fixed when it
 * was closed or soft-closed (by member key: see `memberKey` in the pools feature; a member with no cut
 * then has none; empty while open).
 */
export type Period = { id: number; name: string; from: string; to: string; closed: boolean; closedTotal: string | null;
  personTotals?: Record<string, string>; softClosed?: boolean; cap?: number | null;
  personCarried?: Record<string, string>; personOpening?: Record<string, string>; locked?: boolean;
  poolCuts?: Record<string, string> };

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
 * The status a claim had at the end of a day (yyyy-mm-dd), as its status log records it (each line
 * dated the sheet's today when the change was made); undefined when it was added after that day.
 */
export function statusAt(claim: Claim, day: string): ClaimStatus | undefined {
  let status: ClaimStatus | undefined;
  for (const line of claim.log) {
    const m = /^(\S+) by .* on (\d{4}-\d{2}-\d{2}) due=\S*$/.exec(line);
    if (m && m[2] <= day) status = m[1] as ClaimStatus;
  }
  return status;
}

/**
 * Whether a claim counts toward a period: by the live rules (deferral, holds), applied to the
 * status it had at the end of the period's last day.
 */
function countsInPeriod(period: Period, claim: Claim, person: Person, today: string | undefined): boolean {
  const status = statusAt(claim, period.to);
  if (status === undefined) return false;
  // A hold covers only a claim that is open now (and was then): one since settled or voided is not held.
  return counts({ ...claim, status }, isOpen(claim) ? person : undefined, today);
}

/**
 * A person's due-total for a period, in hundredths: while the period is closed or soft-closed, the
 * figure fixed for them then (0 for someone added since); else the figures as shown now (late
 * charge included) of their claims dated in it that counted by the status each had at the end of
 * the period's last day.
 */
export function personPeriodDue(period: Period, person: Person, claims: Claim[], rates: Rate[] | undefined,
                                floor: FloorOn, late: Late): bigint {
  if (period.closed || period.softClosed) {
    const fixed = period.personTotals?.[String(person.id)];
    return fixed === undefined ? 0n : hundredths(fixed);
  }
  return claims
    .filter((c) => c.personId === person.id && countsInPeriod(period, c, person, late.today) && period.from <= c.dueBy && c.dueBy <= period.to)
    .reduce((sum, c) => sum + (claimDue(c, person, rates, floor, late) ?? 0n), 0n);
}

/** A period's due-total, in hundredths: the sum of everyone's due-total for it. */
export function periodDueHundredths(period: Period, claims: Claim[], people: Person[], rates: Rate[] | undefined,
                                    floor: FloorOn, late: Late): bigint {
  return people.reduce((sum, p) => sum + personPeriodDue(period, p, claims, rates, floor, late), 0n);
}

/** How many claims belong to a period (their due-by falls in it), VOID and DELETED claims left out. */
export function periodClaimsCount(period: Period, claims: Claim[]): number {
  return claims.filter((c) => c.status !== 'VOID' && c.status !== 'DELETED'
    && period.from <= c.dueBy && c.dueBy <= period.to).length;
}

/** A period's due-total, as shown: the sum of everyone's due-total for it. */
export function periodDueTotal(period: Period, claims: Claim[], people: Person[], rates: Rate[] | undefined,
                               floor: FloorOn, late: Late): string {
  return showHundredths(periodDueHundredths(period, claims, people, rates, floor, late));
}

/**
 * A person's carried figure for a period, in hundredths: while the period is closed or soft-closed,
 * the figure fixed for them then (0 for someone added since); else the live figures (late charge included) of
 * their claims that count which belong to a period ending before this one starts and were still
 * OPEN or PENDING at the end of this period's last day (by the status log), plus their opening
 * balance for the period.
 */
export function personPeriodCarried(period: Period, periods: Period[], person: Person, claims: Claim[],
                                    rates: Rate[] | undefined, floor: FloorOn, late: Late): bigint {
  if (period.closed || period.softClosed) {
    const fixed = period.personCarried?.[String(person.id)];
    return fixed === undefined ? 0n : hundredths(fixed);
  }
  const earlier = periods.filter((q) => q.to < period.from);
  const opening = period.personOpening?.[String(person.id)];
  return (opening === undefined ? 0n : hundredths(opening)) + claims
    .filter((c) => {
      if (c.personId !== person.id) return false;
      if (!earlier.some((q) => q.from <= c.dueBy && c.dueBy <= q.to)) return false;
      const status = statusAt(c, period.to);
      if (status !== 'OPEN' && status !== 'PENDING') return false;
      return countsInPeriod(period, c, person, late.today);
    })
    .reduce((sum, c) => sum + (claimDue(c, person, rates, floor, late) ?? 0n), 0n);
}
