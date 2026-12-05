import { useQuery } from '@tanstack/react-query';
import { getJson, postJson } from '../../api/http';
import { sheetKey } from '../sheet/sheetQuery';

/** A period as the store holds it: a name unique on the sheet, and a from and to date
 *  (yyyy-MM-dd), both inclusive. A sheet's periods never overlap. */
export type Period = {
  id: number;
  name: string;
  from: string;
  to: string;
  /** A closed period's due-total is fixed (closedTotal), and no claim whose due-by is in it may change. */
  closed: boolean;
  closedTotal: string | null;
  /** Each person's due-total for the period, fixed when it was closed (by person id); empty while
   *  open. A person added since has none (0.00). */
  closedPersonTotals: Record<string, string>;
  /** Each person's carried figure for the period, fixed when it was closed (by person id); empty
   *  while open. A person added since has none (0.00). */
  closedPersonCarried: Record<string, string>;
  /** Each person's opening balance for the period (by person id), part of their carried figure;
   *  a person with none has 0.00. */
  openings: Record<string, string>;
  /** A soft-closed period is closed (its figures fixed), yet claims whose due-by is in it may still change. */
  soft: boolean;
  /** The most OPEN or PENDING claims each person may have in the period; null for no cap. */
  cap: number | null;
  /** A locked period (locked by a steward) cannot be reopened until it is unlocked. */
  locked: boolean;
};
/** A new period; `cap` is a whole number of at least 1, null for none. */
export type PeriodInput = { name: string; from: string; to: string; cap: number | null };

// Kept under the sheet's key, so (re-)loading a sheet drops it and re-reads it from the store.
export const periodsKey = (sheetId: string) => [...sheetKey(sheetId), 'periods'] as const;

const base = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}/periods`;

/** The sheet's periods, by from-date. */
export function usePeriods(sheetId: string, user: string, enabled = true) {
  return useQuery({
    queryKey: periodsKey(sheetId),
    queryFn: () => getJson<Period[]>(base(sheetId), user),
    enabled: enabled && sheetId !== '' && user !== '',
  });
}

/** Add a period; the server refuses (400) a to-date before the from-date, and (409) a name already
 *  used on the sheet or dates overlapping another period. */
export function addPeriod(sheetId: string, input: PeriodInput, user: string) {
  return postJson<Period>(base(sheetId), input, user);
}

/** Generate one period per calendar month (named yyyy-mm, first to last day) from the from-date's
 *  month to the to-date's month, leaving out months whose name is taken or whose days overlap a
 *  period; a blank date is the sheet's today. The server refuses (400) a to-date before the
 *  from-date. Resolves to how many were made. */
export function generatePeriods(sheetId: string, input: { from: string | null; to: string | null }, user: string) {
  return postJson<{ made: number }>(`${base(sheetId)}/generate`, input, user);
}

/** Generate a fiscal year's twelve monthly periods (FY<year>, from the first day of the sheet's
 *  fiscal start month in that year), exactly as generatePeriods does; a null year is the fiscal
 *  year of the sheet's today. The server refuses (400) a year that is not one. Resolves to how many were made. */
export function generateFiscalYear(sheetId: string, year: number | null, user: string) {
  return postJson<{ made: number }>(`${base(sheetId)}/generate-fiscal-year`, { year }, user);
}

/** Generate the four calendar quarters of a year as periods named <yyyy>-Q1 to <yyyy>-Q4, each as
 *  the period form would add it, leaving out a quarter whose name is taken or whose days overlap a
 *  period; a null year is the year of the sheet's today. The server refuses (400) a year that is not
 *  one. Resolves to how many were made. */
export function generateQuarters(sheetId: string, year: number | null, user: string) {
  return postJson<{ made: number }>(`${base(sheetId)}/generate-quarters`, { year }, user);
}

/** Paste opening balances: lines of name,period,amount (a person by name or alias, a period on the
 *  sheet, an amount of two decimals, 0.00 or more), each added to the person's opening balance for
 *  the period. The server checks every line first and refuses (422) the whole paste on any bad
 *  line. Resolves to how many lines went through. */
export function importOpenings(sheetId: string, text: string, user: string) {
  return postJson<{ added: number }>(`${base(sheetId)}/openings`, { text }, user);
}

/** Close a period, fixing its due-total; the server refuses (403) a role the permission matrix does
 *  not allow, and (409) one already closed. */
export function closePeriod(sheetId: string, id: number, user: string) {
  return postJson<Period>(`${base(sheetId)}/${id}/close`, {}, user);
}

/** Soft-close an open period, fixing its figures while its claims may still change; the server
 *  refuses (403) a role the permission matrix does not allow to close, and (409) one already closed. */
export function softClosePeriod(sheetId: string, id: number, user: string) {
  return postJson<Period>(`${base(sheetId)}/${id}/soft-close`, {}, user);
}

/** Reopen a closed period, making its due-total live again; the server refuses (403) a role the
 *  permission matrix does not allow (by the standing rule, anyone but a steward), and (409) a period that is not closed. */
export function reopenPeriod(sheetId: string, id: number, user: string) {
  return postJson<Period>(`${base(sheetId)}/${id}/reopen`, {}, user);
}

/** Lock (or unlock) a period; the server refuses (403) anyone but a steward, and (409) a period
 *  already locked (or not locked). */
export function lockPeriod(sheetId: string, id: number, lock: boolean, user: string) {
  return postJson<Period>(`${base(sheetId)}/${id}/${lock ? 'lock' : 'unlock'}`, {}, user);
}

/** The period whose dates contain a date (yyyy-MM-dd), or undefined when none does. */
export function periodOf(periods: Period[] | undefined, date: string): Period | undefined {
  return (periods ?? []).find((p) => p.from <= date && date <= p.to);
}

/** Roll a fiscal year over: generate the next fiscal year's periods as the fiscal year generator
 *  does, and carry each person's open figure at the old year's end into the new year's first period
 *  as an opening balance. The server refuses (403) anyone but a steward, (409) a year with no
 *  periods and (400) a year that is not one. Resolves to how many periods were made. */
export function rolloverYear(sheetId: string, year: number, user: string) {
  return postJson<{ made: number }>(`${base(sheetId)}/rollover`, { year }, user);
}

/** Undo the sheet's last rollover (its generated periods and the openings it set). The server
 *  refuses (403) anyone but the steward who made it, (409) none to undo, a later sheet-today, or a
 *  generated period a claim now belongs to. */
export function undoRollover(sheetId: string, user: string) {
  return postJson<void>(`${base(sheetId)}/rollover/undo`, {}, user);
}
