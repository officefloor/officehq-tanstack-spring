import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useSubmitMutation } from '../../api/useSubmitMutation';
import { getJson, postJson } from '../../api/http';
import { useCurrentUser } from '../session/session';
import { type Claim, counts, figure, type Late, live, statusAt } from '../claims/claims';
import type { Person } from '../people/people';
import { fromHundredths, hundredths, NA, type Rate } from '../rates/rates';

/** A period: its name (unique on the sheet) and its from and to dates (YYYY-MM-DD), both inclusive. */
export type Period = { id: number; name: string; from: string; to: string;
  /** Whether the period is closed: no claim dated inside it can change. */
  closed: boolean;
  /** The due-total fixed when the period was closed (two decimals); null while open. */
  closedTotal: string | null;
  /** Each person's due-total for the period (by person id, two decimals), fixed when it was closed; empty while open. */
  closedPersonTotals: Record<string, string>;
  /** Each person's carried figure for the period (by person id, two decimals), fixed when it was closed or
   *  soft-closed; empty while open. */
  closedPersonCarried?: Record<string, string>;
  /** Whether the period is soft-closed: its figures are fixed, but claims dated inside it can still change. */
  softClosed?: boolean;
  /** The most OPEN or PENDING claims a person may have in the period; null for no cap. */
  cap?: number | null;
  /** Whether a steward has locked the period: it cannot be reopened while locked. */
  locked?: boolean };

/** Whether the period's figures are fixed: it is closed or soft-closed. */
export const fixed = (p: Period) => p.closed || !!p.softClosed;
/** A period as entered: a blank from-date is the sheet's today. */
export type PeriodFields = { name: string; from: string; to: string; cap: string };

const periodsPath = (sheet: string) => `/api/sheets/${encodeURIComponent(sheet)}/periods`;

/** The sheet's periods, by from-date. */
export function usePeriods(sheet: string) {
  return useQuery({
    queryKey: ['periods', sheet],
    queryFn: () => getJson<Period[]>(periodsPath(sheet)),
  });
}

/** Add a period; the server refuses a name in use, reversed dates or an overlap. */
export function useAddPeriod(sheet: string) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: (f: PeriodFields) => postJson<Period>(periodsPath(sheet), { user, ...f }),
    onSuccess: () => client.invalidateQueries({ queryKey: ['periods', sheet] }),
  });
}

/** Close a period, fixing its due-total; the server refuses one already closed. */
export function useClosePeriod(sheet: string, id: number) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: () => postJson<Period>(`${periodsPath(sheet)}/${id}/close`, { user }),
    onSuccess: () => client.invalidateQueries({ queryKey: ['periods', sheet] }),
  });
}

/** Soft-close a period, fixing its figures while its claims can still change; the server refuses
 *  a role that may not close it and a period already closed or soft-closed. */
export function useSoftClosePeriod(sheet: string, id: number) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: () => postJson<Period>(`${periodsPath(sheet)}/${id}/soft-close`, { user }),
    onSuccess: () => client.invalidateQueries({ queryKey: ['periods', sheet] }),
  });
}

/** A person's due-total for a closed period, fixed at the close: 0.00 for a person added after it. */
export function closedPersonDue(period: Period, personId: number): string {
  return period.closedPersonTotals?.[String(personId)] ?? '0.00';
}

/** A person's carried figure for a closed or soft-closed period, fixed at the close: 0.00 for a person added after it. */
export function closedPersonCarried(period: Period, personId: number): string {
  return period.closedPersonCarried?.[String(personId)] ?? '0.00';
}

/** Reopen a closed period, making its due-total live again; the server refuses anyone but a steward
 *  and a period not closed. */
export function useReopenPeriod(sheet: string, id: number) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: () => postJson<Period>(`${periodsPath(sheet)}/${id}/reopen`, { user }),
    onSuccess: () => client.invalidateQueries({ queryKey: ['periods', sheet] }),
  });
}

/** Lock a period so it cannot be reopened; the server refuses anyone but a steward and a period already locked. */
export function useLockPeriod(sheet: string, id: number) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: () => postJson<Period>(`${periodsPath(sheet)}/${id}/lock`, { user }),
    onSuccess: () => client.invalidateQueries({ queryKey: ['periods', sheet] }),
  });
}

/** Unlock a locked period; the server refuses anyone but a steward and a period not locked. */
export function useUnlockPeriod(sheet: string, id: number) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: () => postJson<Period>(`${periodsPath(sheet)}/${id}/unlock`, { user }),
    onSuccess: () => client.invalidateQueries({ queryKey: ['periods', sheet] }),
  });
}

/** The period whose dates contain the date (YYYY-MM-DD), or undefined when none does. */
export function periodOf(periods: Period[] | undefined, date: string): Period | undefined {
  return periods?.find((p) => p.from <= date && date <= p.to);
}

/** How many claims belong to a period (their due-by, fixed at creation, falls in it), VOID and DELETED claims left out. */
export function periodClaimsCount(period: Period, claims: Claim[]): number {
  return claims.filter((c) => {
    if (c.status === 'VOID' || c.status === 'DELETED') return false;
    const on = c.dueBy ?? c.date;
    return period.from <= on && on <= period.to;
  }).length;
}

/** A period's due-total (or, given a person, that person's share of it): the dues (as their rows show them now, late charges and all)
 *  of the claims whose due-by falls in it and that counted (OPEN, PENDING or SETTLED) at the end of its last day, by the status their
 *  log records then, added up; a claim whose figure is n/a adds nothing. */
export function periodDue(period: Period, claims: Claim[], people: Person[], rates: Rate[] | undefined, floor: string,
  late: Late, personId?: number): string {
  let sum = 0n;
  for (const c of live(claims, people, late.today)) {
    if (personId !== undefined && c.personId !== personId) continue;
    // a claim belongs to the period its due-by (fixed at creation) falls in
    const on = c.dueBy ?? c.date;
    if (on < period.from || on > period.to) continue;
    const then = statusAt(c, period.to);
    if (then !== 'OPEN' && then !== 'PENDING' && then !== 'SETTLED') continue;
    const shown = figure(c, rates, people.find((p) => p.id === c.personId)?.grades, floor, late);
    if (shown !== NA) sum += hundredths(shown);
  }
  return fromHundredths(sum);
}

/** The sheet's opening balances: by period id, each person's (by person id, two decimals). */
export type Openings = Record<string, Record<string, string>>;

/** The sheet's opening balances, each part of its person's carried figure for its period. */
export function useOpenings(sheet: string) {
  return useQuery({
    queryKey: ['openings', sheet],
    queryFn: () => getJson<Openings>(`/api/sheets/${encodeURIComponent(sheet)}/openings`),
  });
}

/** A person's carried figure for a period: the dues (as their rows show them now) of their claims that belong to a period
 *  of the sheet ending before this one starts and were still OPEN or PENDING at the end of this period's last day, by the
 *  status their log records then, added up, with their opening balance for the period; 0.00 when nothing is carried. */
export function carriedDue(period: Period, periods: Period[], claims: Claim[], people: Person[], rates: Rate[] | undefined,
  floor: string, late: Late, personId: number, openings?: Openings): string {
  const earlier = periods.filter((p) => p.to < period.from);
  let sum = hundredths(openings?.[String(period.id)]?.[String(personId)] ?? '0.00');
  for (const c of live(claims, people, late.today)) {
    if (c.personId !== personId) continue;
    const on = c.dueBy ?? c.date;
    if (!earlier.some((p) => p.from <= on && on <= p.to)) continue;
    const then = statusAt(c, period.to);
    if (then !== 'OPEN' && then !== 'PENDING') continue;
    const shown = figure(c, rates, people.find((p) => p.id === c.personId)?.grades, floor, late);
    if (shown !== NA) sum += hundredths(shown);
  }
  return fromHundredths(sum);
}

/** A period's classic due-total (or, given a person, that person's share of it): like `periodDue`, but each claim counts by
 *  its status now (OPEN, PENDING or SETTLED) rather than by its status at the end of the period. */
export function periodDueNow(period: Period, claims: Claim[], people: Person[], rates: Rate[] | undefined, floor: string,
  late: Late, personId?: number): string {
  let sum = 0n;
  for (const c of live(claims, people, late.today)) {
    if (personId !== undefined && c.personId !== personId) continue;
    const on = c.dueBy ?? c.date;
    if (on < period.from || on > period.to) continue;
    if (!counts(c)) continue;
    const shown = figure(c, rates, people.find((p) => p.id === c.personId)?.grades, floor, late);
    if (shown !== NA) sum += hundredths(shown);
  }
  return fromHundredths(sum);
}

/** Generate one period per calendar month between two dates (a blank from-date is the sheet's today);
 *  the server leaves out months already taken and refuses a to-date before the from-date. */
export function useGeneratePeriods(sheet: string) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: (f: { from: string; to: string }) =>
      postJson<{ made: number }>(`${periodsPath(sheet)}/generate`, { user, ...f }),
    onSuccess: () => client.invalidateQueries({ queryKey: ['periods', sheet] }),
  });
}

/** A fiscal year as entered: its year yyyy (of FY<yyyy>). */
export const FISCAL_YEAR = /^\d{4}$/;

/** The fiscal year a date (YYYY-MM-DD) falls in, given the sheet's fiscal start month (1 to 12): named
 *  FY<yyyy> by the calendar year its first day falls in. */
export function fiscalYearOf(date: string, startMonth: number): string {
  const year = Number(date.slice(0, 4));
  const month = Number(date.slice(5, 7));
  return `FY${month >= startMonth ? year : year - 1}`;
}

/** Generate the twelve monthly periods of a fiscal year (from the first day of the sheet's fiscal start
 *  month in that year), as the period generator does; the server leaves out months already taken. */
export function useGenerateFiscalYear(sheet: string) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: (year: string) => postJson<{ made: number }>(`${periodsPath(sheet)}/generate-fy`, { user, year }),
    onSuccess: () => client.invalidateQueries({ queryKey: ['periods', sheet] }),
  });
}

/** Generate the four calendar quarters of a year as periods yyyy-Q1 to yyyy-Q4, each as the period form
 *  would add it; the server leaves out quarters already taken or overlapping. */
export function useGenerateQuarters(sheet: string) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: (year: string) =>
      postJson<{ made: number }>(`${periodsPath(sheet)}/generate-quarters`, { user, year }),
    onSuccess: () => client.invalidateQueries({ queryKey: ['periods', sheet] }),
  });
}

/** Roll a fiscal year over: generate the next fiscal year's twelve periods and carry each person's open
 *  figure at the end of the old year into the new year's first period; the server refuses anyone but a
 *  steward and a year with no periods. */
export function useRollover(sheet: string) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: (year: string) => postJson<{ made: number }>(`${periodsPath(sheet)}/rollover`, { user, year }),
    onSuccess: () => {
      client.invalidateQueries({ queryKey: ['periods', sheet] });
      client.invalidateQueries({ queryKey: ['openings', sheet] });
    },
  });
}

/** Undo the sheet's last rollover: its generated periods are removed and the opening balances it set taken
 *  back; the server refuses anyone but the steward who made it, a later day, and a generated period a claim
 *  now belongs to. */
export function useRolloverUndo(sheet: string) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: () => postJson<void>(`${periodsPath(sheet)}/rollover/undo`, { user }),
    onSuccess: () => {
      client.invalidateQueries({ queryKey: ['periods', sheet] });
      client.invalidateQueries({ queryKey: ['openings', sheet] });
    },
  });
}
