import { useQuery } from '@tanstack/react-query';
import { asUser, getJson, postJson } from '../../api/http';
import { useCurrentUser } from '../session/session';
import { sheetKey } from '../sheet/sheet';
import { liveClaims, type Person } from '../people/people';
import { hundredths, type Rate } from '../rates/rates';
import { claimDueCents, counts, type Claim, type LateTerms, type DatedCents } from '../claims/claims';

/** A sheet's period as the store holds it: a name unique on the sheet, and a from and to date
 *  (YYYY-MM-DD), both inclusive. Periods never overlap. A closed period keeps the due-total fixed
 *  when it was closed (closedTotal), and no claim dated in it may change. */
export type Period = {
  id: number; name: string; from: string; to: string; closed: boolean; closedTotal: string | null;
  /** Each person's due-total for the period fixed when it was closed, by person id; empty while open.
   *  A person missing from it (added after the close) has 0.00. */
  personTotals: Record<string, string>;
};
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

/** A person's due-total for the period in cents: once closed, the figure fixed for them when it was
 *  closed (0 for a person added since); else the due of their counted (OPEN and SETTLED) live claims
 *  dated in it, a claim with no figure skipped. */
export function personPeriodDueCents(p: Period, person: Person, claims: Claim[], rates: Rate[] | undefined,
  floor: DatedCents, lateTerms: LateTerms): bigint {
  if (p.closed) {
    const fixed = p.personTotals?.[String(person.id)];
    return fixed == null ? 0n : hundredths(fixed);
  }
  return liveClaims(claims.filter((c) => c.personId === person.id), [person])
    .filter((c) => counts(c) && p.from <= c.date && c.date <= p.to)
    .reduce((sum, c) => {
      const due = claimDueCents(c, rates, person.grades, floor, lateTerms);
      return due === undefined ? sum : sum + due;
    }, 0n);
}

/** A period's due-total in cents: the sum of the people's figures for it (see personPeriodDueCents);
 *  once closed, the total fixed when it was closed, which is that sum. */
export function periodDueCents(p: Period, claims: Claim[], people: Person[], rates: Rate[] | undefined,
  floor: DatedCents, lateTerms: LateTerms): bigint {
  if (p.closed && p.closedTotal != null) return hundredths(p.closedTotal);
  return people.reduce((sum, q) => sum + personPeriodDueCents(p, q, claims, rates, floor, lateTerms), 0n);
}
