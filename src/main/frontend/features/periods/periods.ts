import { useQuery } from '@tanstack/react-query';
import { asUser, getJson, postJson } from '../../api/http';
import { useCurrentUser } from '../session/session';
import { sheetKey } from '../sheet/sheet';
import { liveClaims, type Person } from '../people/people';
import { hundredths, type Rate } from '../rates/rates';
import { claimDueCents, counts, type Claim, type LateTerms } from '../claims/claims';

/** A sheet's period as the store holds it: a name unique on the sheet, and a from and to date
 *  (YYYY-MM-DD), both inclusive. Periods never overlap. A closed period keeps the due-total fixed
 *  when it was closed (closedTotal), and no claim dated in it may change. */
export type Period = { id: number; name: string; from: string; to: string; closed: boolean; closedTotal: string | null };
/** What the period form submits; a blank from-date takes the sheet's today (decided by the server). */
export type PeriodInput = { name: string; from: string; to: string };

/** Under the sheet's key, so loading the sheet re-reads its periods. */
export const periodsKey = (sheetId: string) => [...sheetKey(sheetId), 'periods'] as const;

const base = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}/periods`;

export function addPeriod(sheetId: string, p: PeriodInput, user: string): Promise<Period> {
  const blank = (v: string) => (v.trim() === '' ? null : v.trim());
  return postJson<Period>(base(sheetId), { name: p.name, from: blank(p.from), to: blank(p.to) }, asUser(user));
}

/** Closes the period, fixing its due-total; the server refuses a period already closed. */
export function closePeriod(sheetId: string, id: number, user: string): Promise<Period> {
  return postJson<Period>(`${base(sheetId)}/${id}/close`, {}, asUser(user));
}

/** Reopens a closed period, its due-total live again; the server refuses anyone but a steward,
 *  and a period not closed. */
export function reopenPeriod(sheetId: string, id: number, user: string): Promise<Period> {
  return postJson<Period>(`${base(sheetId)}/${id}/reopen`, {}, asUser(user));
}

/** The sheet's periods in date order. */
export function usePeriods(sheetId: string) {
  const [user] = useCurrentUser();
  return useQuery({
    queryKey: periodsKey(sheetId),
    queryFn: () => getJson<Period[]>(base(sheetId), asUser(user)),
    enabled: sheetId !== '' && user !== '',
  });
}

/** The period whose dates contain the date (YYYY-MM-DD), or undefined when none does. */
export function periodOf(periods: Period[] | undefined, date: string): Period | undefined {
  return (periods ?? []).find((p) => p.from <= date && date <= p.to);
}

/** A period's due-total in cents: once closed, the total fixed when it was closed; else the due of
 *  the counted (OPEN and SETTLED) live claims dated in it, a claim with no figure skipped. */
export function periodDueCents(p: Period, claims: Claim[], people: Person[], rates: Rate[] | undefined,
  floor: bigint, lateTerms: LateTerms): bigint {
  if (p.closed && p.closedTotal != null) return hundredths(p.closedTotal);
  const gradesOf = new Map(people.map((q) => [q.id, q.grades]));
  return liveClaims(claims, people)
    .filter((c) => counts(c) && p.from <= c.date && c.date <= p.to)
    .reduce((sum, c) => {
      const grades = gradesOf.get(c.personId);
      const due = grades === undefined ? undefined : claimDueCents(c, rates, grades, floor, lateTerms);
      return due === undefined ? sum : sum + due;
    }, 0n);
}
