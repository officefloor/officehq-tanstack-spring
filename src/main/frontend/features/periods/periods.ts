import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { counts, type Claim } from '../claims/claims';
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
  closedTotal: string | null;
  /** Each person's due-total for the period (by person id), fixed when it was closed; empty while it is open. */
  closedFigures?: Record<string, string>;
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

/** A person's due-total for a period, in hundredths: once closed, the figure fixed for them then (0 for a person
 *  added after); otherwise the due figures of their counted claims dated inside it, added up (an n/a figure adding
 *  nothing). */
export function personPeriodDue(p: Period, person: Person, claims: Claim[], rates: Rate[] | undefined, floor: OnDate,
                                late: Late): bigint {
  if (p.closed) {
    const fixed = p.closedFigures?.[String(person.id)];
    return fixed === undefined ? 0n : hundredths(fixed);
  }
  const held = heldOf(person);
  const grades = gradesOf(person);
  return claims
    .filter((c) => c.personId === person.id && counts(c, held) && p.from <= c.date && c.date <= p.to)
    .reduce((s, c) => s + (claimDue(c, grades, rates, floor, late) ?? 0n), 0n);
}

/** A period's due-total as shown: the sum of the people's due-totals for it ({@link personPeriodDue}). */
export function periodDueTotal(p: Period, claims: Claim[], people: Person[] | undefined, rates: Rate[] | undefined,
                               floor: OnDate, late: Late): string {
  return format((people ?? []).reduce((s, x) => s + personPeriodDue(p, x, claims, rates, floor, late), 0n));
}
