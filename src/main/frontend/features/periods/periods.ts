import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { counts, type Claim } from '../claims/claims';
import { gradesOf, heldIds, type Person } from '../people/people';
import { claimDue, format, type Late, type Rate } from '../rates/rates';

/** A period of the sheet: a name unique on the sheet, from and to dates (YYYY-MM-DD) both inclusive; once closed, its
 *  due-total fixed at that moment (null while open). */
export type Period = { id: number; name: string; from: string; to: string; closed: boolean; closedTotal: string | null };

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

/** A period's due-total as shown: once closed, the total fixed then; otherwise the due figures of the counted claims
 *  dated inside it, added up (an n/a figure adding nothing). */
export function periodDueTotal(p: Period, claims: Claim[], people: Person[] | undefined, rates: Rate[] | undefined,
                               floor: string, late: Late): string {
  if (p.closed && p.closedTotal !== null) return p.closedTotal;
  const grades = new Map((people ?? []).map((x) => [x.id, gradesOf(x)]));
  const held = heldIds(people);
  const sum = claims
    .filter((c) => counts(c, held) && p.from <= c.date && c.date <= p.to)
    .reduce((s, c) => s + (claimDue(c, grades.get(c.personId), rates, floor, late) ?? 0n), 0n);
  return format(sum);
}
