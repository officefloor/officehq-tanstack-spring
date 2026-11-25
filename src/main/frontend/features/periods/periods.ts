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
  id: number; name: string; from: string; to: string; closed: boolean;
  /** Soft-closed: its figures are fixed as for a close, but claims dated in it may still change. */
  soft: boolean;
  closedTotal: string | null;
  /** Each person's due-total for the period fixed when it was closed, by person id; empty while open.
   *  A person missing from it (added after the close) has 0.00. */
  personTotals: Record<string, string>;
  /** Each person's carried figure for the period fixed when it was closed (or soft-closed), by
   *  person id; empty while open. A person missing from it (added after the close) has 0.00. */
  personCarried?: Record<string, string>;
  /** Each person's opening balance for the period (the sum of the amounts pasted for them), by
   *  person id; added to their carried figure while the period is open. */
  personOpening?: Record<string, string>;
  /** The fiscal year its from-date falls in, named FY and the calendar year its first day falls in. */
  fy: string;
  /** The most OPEN or PENDING claims in it a person may have before opening another is refused; null: no cap. */
  cap: number | null;
  /** Locked by a steward: it cannot be reopened until unlocked. */
  locked: boolean;
};
/** What the period form submits; a blank from-date takes the sheet's today (decided by the server),
 *  a blank cap is none. */
export type PeriodInput = { name: string; from: string; to: string; cap: string };

/** Under the sheet's key, so loading the sheet re-reads its periods. */
export const periodsKey = (sheetId: string) => [...sheetKey(sheetId), 'periods'] as const;

const base = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}/periods`;

export function addPeriod(sheetId: string, p: PeriodInput, user: string): Promise<Period> {
  const blank = (v: string) => (v.trim() === '' ? null : v.trim());
  const cap = p.cap.trim();
  // A cap is a whole number of at least 1 (the server refuses 0); anything else is refused before sending.
  if (cap !== '' && !/^\d{1,9}$/.test(cap)) return Promise.reject(new Error('a cap is a whole number'));
  return postJson<Period>(base(sheetId),
    { name: p.name, from: blank(p.from), to: blank(p.to), cap: cap === '' ? null : Number(cap) }, asUser(user));
}

/** What the generate form submits; a blank from-date takes the sheet's today (decided by the server). */
export type GenerateInput = { from: string; to: string };
export type Generated = { count: number; periods: Period[] };

/** Generates one period per calendar month from the from-date's month to the to-date's month,
 *  skipping a month whose name is taken or whose days overlap a period; the server refuses a
 *  to-date before the from-date. */
export function generatePeriods(sheetId: string, g: GenerateInput, user: string): Promise<Generated> {
  const blank = (v: string) => (v.trim() === '' ? null : v.trim());
  return postJson<Generated>(`${base(sheetId)}/generate`, { from: blank(g.from), to: blank(g.to) }, asUser(user));
}

/** Generates the twelve monthly periods of the fiscal year FY<year>, as generatePeriods does; the
 *  year is a whole number, else refused before anything is sent. */
export function generateFiscalYear(sheetId: string, year: string, user: string): Promise<Generated> {
  const y = year.trim();
  if (!/^\d{1,4}$/.test(y) || Number(y) < 1) return Promise.reject(new Error('a year is a whole number like 2026'));
  return postJson<Generated>(`${base(sheetId)}/generate-fy`, { year: Number(y) }, asUser(user));
}

/** Generates the four calendar quarters of the year as periods named <yyyy>-Q1 to <yyyy>-Q4,
 *  skipping a quarter whose name is taken or whose days overlap a period; the year is a whole
 *  number, else refused before anything is sent. */
export function generateQuarters(sheetId: string, year: string, user: string): Promise<Generated> {
  const y = year.trim();
  if (!/^\d{1,4}$/.test(y) || Number(y) < 1) return Promise.reject(new Error('a year is a whole number like 2026'));
  return postJson<Generated>(`${base(sheetId)}/generate-quarters`, { year: Number(y) }, asUser(user));
}

/** Closes the period, fixing its due-total; the server refuses a period already closed. */
export function closePeriod(sheetId: string, id: number, user: string): Promise<Period> {
  return postJson<Period>(`${base(sheetId)}/${id}/close`, {}, asUser(user));
}

/** Soft-closes the period, fixing its figures while its claims may still change; the server
 *  refuses a period already closed or soft-closed, and a role that may not close. */
export function softClosePeriod(sheetId: string, id: number, user: string): Promise<Period> {
  return postJson<Period>(`${base(sheetId)}/${id}/soft-close`, {}, asUser(user));
}

/** Reopens a closed period, its due-total live again; the server refuses anyone but a steward,
 *  and a period not closed. */
export function reopenPeriod(sheetId: string, id: number, user: string): Promise<Period> {
  return postJson<Period>(`${base(sheetId)}/${id}/reopen`, {}, asUser(user));
}

/** Locks or unlocks the period; the server refuses anyone but a steward, locking a locked period
 *  and unlocking one not locked. */
export function lockPeriod(sheetId: string, id: number, lock: boolean, user: string): Promise<Period> {
  return postJson<Period>(`${base(sheetId)}/${id}/${lock ? 'lock' : 'unlock'}`, {}, asUser(user));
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

/** The status a claim had at the end of the day (YYYY-MM-DD), as its status log records it: its last
 *  log line made on or before that day; undefined when it has none by then (added after). */
export function statusAsOf(c: Claim, day: string): string | undefined {
  let status: string | undefined;
  for (const line of c.log ?? []) {
    const m = /^(\S+) by .* on (\d{4}-\d{2}-\d{2}) due=/.exec(line);
    if (m && m[2] <= day) status = m[1];
  }
  return status;
}

/** A person's due-total for the period in cents: once closed, the figure fixed for them when it was
 *  closed (0 for a person added since); else the due now of their live claims due by a day in it that
 *  counted (OPEN, PENDING or SETTLED) at the end of its last day, as their status logs record it,
 *  a claim with no figure skipped. */
export function personPeriodDueCents(p: Period, person: Person, claims: Claim[], rates: Rate[] | undefined,
  floor: DatedCents, lateTerms: LateTerms, today: string): bigint {
  if (p.closed || p.soft) {
    const fixed = p.personTotals?.[String(person.id)];
    return fixed == null ? 0n : hundredths(fixed);
  }
  return liveClaims(claims.filter((c) => c.personId === person.id), [person], today)
    .filter((c) => {
      const atEnd = statusAsOf(c, p.to);
      return atEnd !== undefined && counts({ ...c, status: atEnd as Claim['status'] }) && p.from <= c.dueBy && c.dueBy <= p.to;
    })
    .reduce((sum, c) => {
      const due = claimDueCents(c, rates, person.grades, floor, lateTerms);
      return due === undefined ? sum : sum + due;
    }, 0n);
}

/** How many claims belong to the period: those due by a day in it, VOID and DELETED claims left out. */
export function periodClaimsCount(p: Period, claims: Claim[]): number {
  return claims.filter((c) => c.status !== 'VOID' && c.status !== 'DELETED' && p.from <= c.dueBy && c.dueBy <= p.to).length;
}

/** A period's due-total in cents: the sum of the people's figures for it (see personPeriodDueCents);
 *  once closed, the total fixed when it was closed, which is that sum. */
export function periodDueCents(p: Period, claims: Claim[], people: Person[], rates: Rate[] | undefined,
  floor: DatedCents, lateTerms: LateTerms, today: string): bigint {
  if ((p.closed || p.soft) && p.closedTotal != null) return hundredths(p.closedTotal);
  return people.reduce((sum, q) => sum + personPeriodDueCents(p, q, claims, rates, floor, lateTerms, today), 0n);
}

/** A period's classic due-total in cents: once closed (or soft-closed), the total fixed when it was
 *  closed; else, for every person, the due now of their live claims due by a day in it that count by
 *  their status now (OPEN, PENDING or SETTLED), a claim with no figure skipped. */
export function classicPeriodDueCents(p: Period, claims: Claim[], people: Person[], rates: Rate[] | undefined,
  floor: DatedCents, lateTerms: LateTerms, today: string): bigint {
  if ((p.closed || p.soft) && p.closedTotal != null) return hundredths(p.closedTotal);
  let sum = 0n;
  for (const person of people) {
    for (const c of liveClaims(claims.filter((x) => x.personId === person.id), [person], today)) {
      if (!counts(c) || c.dueBy < p.from || p.to < c.dueBy) continue;
      sum += claimDueCents(c, rates, person.grades, floor, lateTerms) ?? 0n;
    }
  }
  return sum;
}

/** A person's carried figure for the period in cents: once closed (or soft-closed), the figure fixed
 *  for them when it was closed (0 for a person added since); else their opening balance for it plus the due now of their live claims that count
 *  and belong to (are due by a day in) a period ending before this one starts, that were still OPEN
 *  or PENDING at the end of this period's last day, as their status logs record it; a claim with no
 *  figure skipped. */
export function personPeriodCarriedCents(p: Period, periods: Period[], person: Person, claims: Claim[],
  rates: Rate[] | undefined, floor: DatedCents, lateTerms: LateTerms, today: string): bigint {
  if (p.closed || p.soft) {
    const fixed = p.personCarried?.[String(person.id)];
    return fixed == null ? 0n : hundredths(fixed);
  }
  const opening = p.personOpening?.[String(person.id)];
  return liveClaims(claims.filter((c) => c.personId === person.id), [person], today)
    .filter((c) => {
      const home = periodOf(periods, c.dueBy);
      if (home === undefined || !(home.to < p.from)) return false;
      const atEnd = statusAsOf(c, p.to);
      return atEnd === 'OPEN' || atEnd === 'PENDING';
    })
    .reduce((sum, c) => {
      const due = claimDueCents(c, rates, person.grades, floor, lateTerms);
      return due === undefined ? sum : sum + due;
    }, opening == null ? 0n : hundredths(opening));
}

/** How many pasted opening lines went through. */
export type OpeningsResult = { added: number };

/** Adds each pasted line's amount (name,period,amount) to the person's opening balance for the
 *  period, or none when any line is refused. */
export function importOpenings(sheetId: string, text: string, user: string): Promise<OpeningsResult> {
  return postJson<OpeningsResult>(`${base(sheetId)}/openings`, { text }, asUser(user));
}

/** How many periods a rollover made. */
export type RolloverResult = { made: number };

/** Rolls fiscal year FY<year> over: generates the next fiscal year's periods and carries each
 *  person's open figure into its first period; the year is a whole number, else refused before
 *  anything is sent. The server refuses anyone but a steward and a year with no periods. */
export function rolloverYear(sheetId: string, year: string, user: string): Promise<RolloverResult> {
  const y = year.trim();
  if (!/^\d{1,4}$/.test(y) || Number(y) < 1) return Promise.reject(new Error('a year is a whole number like 2026'));
  return postJson<RolloverResult>(`${base(sheetId)}/rollover`, { year: Number(y) }, asUser(user));
}

/** Undoes the sheet's last rollover: removes the periods it generated and takes back the opening
 *  balances it set. The server refuses anyone but the steward who made it, a later sheet-today, and
 *  a rollover with a claim now in one of its periods. */
export function undoRollover(sheetId: string, user: string): Promise<void> {
  return postJson<void>(`${base(sheetId)}/rollover/undo`, {}, asUser(user));
}
