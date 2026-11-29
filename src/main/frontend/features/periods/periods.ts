import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { counts, isOpen, type Claim, type ClaimStatus, type Held } from '../claims/claims';
import { gradesOf, heldOf, type Person } from '../people/people';
import { claimDue, format, hundredths, type Late, type Rate, type OnDate } from '../rates/rates';

/** A period of the sheet: a name unique on the sheet, from and to dates (YYYY-MM-DD) both inclusive; once closed, its
 *  due-total fixed at that moment (null while open). */
export type Period = {
  id: number;
  name: string;
  from: string;
  to: string;
  closed: boolean;
  /** Soft-closed: its figures are fixed as for a close, but claims dated inside it can still change. */
  softClosed: boolean;
  /** Locked by a steward: a locked period cannot be reopened. */
  locked?: boolean;
  closedTotal: string | null;
  /** Each person's due-total for the period (by person id), fixed when it was closed; empty while it is open. */
  closedFigures?: Record<string, string>;
  /** Each person's carried figure for the period (by person id), fixed when it was closed; empty while it is open. */
  closedCarried?: Record<string, string>;
  /** Each person's opening balance for the period (by person id), pasted; added to their carried figure. */
  openings?: Record<string, string>;
  /** The most OPEN or PENDING claims a person may have in it (by due-by); null for no cap. */
  cap?: number | null;
};

/** Under ['sheet', id], so loading the sheet re-reads it from the store. */
export const periodsKey = (sheet: string) => ['sheet', sheet, 'periods'] as const;

/** The sheet's periods, by from-date. */
export function usePeriods(sheet: string) {
  return useQuery({
    queryKey: periodsKey(sheet),
    queryFn: () => getJson<Period[]>(`/api/sheets/${encodeURIComponent(sheet)}/periods`),
  });
}

/** The period whose dates contain `date`, or undefined when none does (periods never overlap). */
export function periodOf(periods: Period[] | undefined, date: string): Period | undefined {
  return (periods ?? []).find((p) => p.from <= date && date <= p.to);
}

const LOG_LINE = /^(\S+) by .* on (\d{4}-\d{2}-\d{2}) due=\S+$/;

/** The status a claim had at the end of `end` (YYYY-MM-DD), as its status log records it: that of the last line made
 *  on or before that day; undefined when the claim was added after it. A claim with no log (added before the log was
 *  kept) is taken at its status now. */
export function statusAt(c: Claim, end: string): ClaimStatus | undefined {
  if (!c.log || c.log.length === 0) return c.status;
  let at: ClaimStatus | undefined;
  for (const line of c.log) {
    const m = LOG_LINE.exec(line);
    if (m && m[2] <= end) at = m[1] as ClaimStatus;
  }
  return at;
}

/** Whether a claim counts in a period: by the live rules ({@link counts}), taken at the status it had at the end of
 *  the period's last day ({@link statusAt}); not at all when it was added after. */
export function countsInPeriod(c: Claim, p: Period, held: Held): boolean {
  const status = statusAt(c, p.to);
  // a hold sets aside only a claim that is still open
  return status !== undefined && counts({ ...c, status, held: isOpen(c) && c.held }, isOpen(c) ? held : undefined);
}

/** A person's due-total for a period, in hundredths: once closed, the figure fixed for them then (0 for a person
 *  added after); otherwise the due figures (as shown now) of their claims due by a date inside it (a claim belongs to the period of its due-by) that counted at the end of
 *  its last day ({@link countsInPeriod}), added up (an n/a figure adding nothing). */
export function personPeriodDue(p: Period, person: Person, claims: Claim[], rates: Rate[] | undefined, floor: OnDate,
                                late: Late): bigint {
  if (p.closed || p.softClosed) {
    const fixed = p.closedFigures?.[String(person.id)];
    return fixed === undefined ? 0n : hundredths(fixed);
  }
  const held = heldOf(person);
  const grades = gradesOf(person);
  return claims
    .filter((c) => c.personId === person.id && countsInPeriod(c, p, held) && p.from <= c.dueBy && c.dueBy <= p.to)
    .reduce((s, c) => s + (claimDue(c, grades, rates, floor, late) ?? 0n), 0n);
}

/** A person's carried figure for a period, in hundredths: once closed or soft-closed, the figure fixed for them then
 *  (0 for a person added after); otherwise their opening balance for it, and the due figures (as shown now) of their claims that belong
 *  (by due-by) to a period ending before this one starts, that count at the end of this period's last day
 *  ({@link countsInPeriod}) and were then still OPEN or PENDING ({@link statusAt}), added up (an n/a figure adding
 *  nothing). */
export function personPeriodCarried(p: Period, periods: Period[], person: Person, claims: Claim[],
                                    rates: Rate[] | undefined, floor: OnDate, late: Late): bigint {
  if (p.closed || p.softClosed) {
    const fixed = p.closedCarried?.[String(person.id)];
    return fixed === undefined ? 0n : hundredths(fixed);
  }
  const held = heldOf(person);
  const grades = gradesOf(person);
  const opening = p.openings?.[String(person.id)];
  return claims
    .filter((c) => {
      if (c.personId !== person.id) return false;
      const home = periodOf(periods, c.dueBy);
      if (!home || home.to >= p.from) return false;
      const status = statusAt(c, p.to);
      return (status === 'OPEN' || status === 'PENDING') && countsInPeriod(c, p, held);
    })
    .reduce((s, c) => s + (claimDue(c, grades, rates, floor, late) ?? 0n), opening === undefined ? 0n : hundredths(opening));
}

/** How many claims belong to a period (by due-by, {@link periodOf}), VOID and DELETED claims left out. */
export function periodClaimsCount(p: Period, claims: Claim[]): number {
  return claims.filter((c) => c.status !== 'VOID' && c.status !== 'DELETED' && p.from <= c.dueBy && c.dueBy <= p.to)
    .length;
}

/** A period's due-total as shown: the sum of the people's due-totals for it ({@link personPeriodDue}). */
export function periodDueTotal(p: Period, claims: Claim[], people: Person[] | undefined, rates: Rate[] | undefined,
                               floor: OnDate, late: Late): string {
  return format((people ?? []).reduce((s, x) => s + personPeriodDue(p, x, claims, rates, floor, late), 0n));
}

/** The fiscal year a date (YYYY-MM-DD) falls in, FY<yyyy>: each runs twelve months from the first day of the start
 *  month (1 to 12), named by the calendar year that first day falls in. */
export function fiscalYearOf(date: string, startMonth: number): string {
  const year = Number(date.slice(0, 4));
  const month = Number(date.slice(5, 7));
  return `FY${month >= startMonth ? year : year - 1}`;
}
