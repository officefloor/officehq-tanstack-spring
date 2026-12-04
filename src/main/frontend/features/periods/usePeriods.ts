import { useMutation, useQuery } from '@tanstack/react-query';
import { getJson, postJson } from '../../api/http';
import { queryClient } from '../../query/queryClient';

/** A period as the server reports it: a name unique on the sheet, from and to a date (yyyy-mm-dd), inclusive. */
export type Period = { id: number; name: string; from: string; to: string;
  /** Whether the period is closed: no claim dated inside it can then change. */
  closed: boolean;
  /** Whether the period is soft-closed: its figures are fixed, but claims inside it can still change. */
  soft: boolean;
  /** The due-total fixed when it was closed or soft-closed (two decimals); null while open. */
  closedTotal: string | null;
  /** Each person's due-total for it fixed when it was closed or soft-closed, by person id (one not in it: 0.00); null while open. */
  personTotals: Record<string, string> | null;
  /** Each person's carried figure for it fixed when it was closed or soft-closed, by person id (one not in it: 0.00); null while open. */
  personCarried: Record<string, string> | null;
  /** Each person's opening balance for it (the sum of the pasted lines), by person id (one with none is left out);
   *  added to their carried figure while the period is open. */
  personOpening: Record<string, string>;
  /** The fiscal year its from-date falls in: FY<yyyy>, by the calendar year of that fiscal year's first day. */
  fy: string;
  /** The most OPEN or PENDING claims a person may have in it; null: no cap. */
  cap: number | null;
  /** Whether a steward has locked it: a locked period cannot be reopened. */
  locked: boolean;
  /** How many claims belong to it (due-by inside it), VOID and DELETED claims left out. */
  claimsCount: number };
/** The period form: a blank from-date is the sheet's today; a blank cap is none. */
export type PeriodInput = { name: string; from: string; to: string; cap: string };

const periodsPath = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}/periods`;
const periodsKey = (sheetId: string) => ['sheet', sheetId, 'periods'];

/** The sheet's periods, earliest first, under ['sheet', id, 'periods']. */
export function usePeriods(sheetId: string) {
  return useQuery({ queryKey: periodsKey(sheetId), queryFn: () => getJson<Period[]>(periodsPath(sheetId)) });
}

/** The period whose dates contain the date, or undefined (periods never overlap). */
export function periodOf(periods: Period[], date: string): Period | undefined {
  return periods.find((p) => p.from <= date && date <= p.to);
}

/** Add a period; a bad name or dates, a name in use or an overlap is refused (400/409). */
export function useAddPeriod(sheetId: string) {
  return useMutation({
    mutationFn: (input: PeriodInput) => postJson<Period>(periodsPath(sheetId), input),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) });
    },
  });
}

/** What a generate press asks for: the months between two dates, a fiscal year's twelve months, or
 *  a calendar year's four quarters. */
export type GenerateInput = { from: string; to: string } | { year: string } | { quarters: string };

/** Generate one period per calendar month between two dates (blank from: the sheet's today; a
 *  to-date before the from-date is refused, 400), or the twelve months of the fiscal year
 *  FY<year>, or the four quarters <yyyy>-Q1..Q4 of a calendar year (a year that is not yyyy is
 *  refused, 400). Reports how many were made. */
export function useGeneratePeriods(sheetId: string) {
  return useMutation({
    mutationFn: (input: GenerateInput) =>
      'quarters' in input
        ? postJson<{ made: number }>(`${periodsPath(sheetId)}/generate-quarters`, { year: input.quarters })
        : 'year' in input
        ? postJson<{ made: number }>(`${periodsPath(sheetId)}/generate-fy`, input)
        : postJson<{ made: number }>(`${periodsPath(sheetId)}/generate`, input),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) });
    },
  });
}

/** Close a period, fixing its due-total; one already closed is refused (409). Claims are re-read
 *  too, since what they allow changes with it. */
export function useClosePeriod(sheetId: string, name: string) {
  return useMutation({
    mutationFn: () => postJson<Period>(`${periodsPath(sheetId)}/${encodeURIComponent(name)}/close`, {}),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) });
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId, 'claims'] });
    },
  });
}

/** Soft-close a period, fixing its figures while claims inside it can still change; one already
 *  closed or soft-closed is refused (409). */
export function useSoftClosePeriod(sheetId: string, name: string) {
  return useMutation({
    mutationFn: () => postJson<Period>(`${periodsPath(sheetId)}/${encodeURIComponent(name)}/soft-close`, {}),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) });
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId, 'claims'] });
    },
  });
}

/** Reopen a closed or soft-closed period, making its due-total live again; only a steward may (403), and one not
 *  closed is refused (409). Claims are re-read too, since what they allow changes with it. */
export function useReopenPeriod(sheetId: string, name: string) {
  return useMutation({
    mutationFn: () => postJson<Period>(`${periodsPath(sheetId)}/${encodeURIComponent(name)}/reopen`, {}),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) });
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId, 'claims'] });
    },
  });
}

/** Lock a period so it cannot be reopened (lock true) or unlock it (lock false); only a steward may (403),
 *  and locking a locked period or unlocking an unlocked one is refused (409). */
export function useLockPeriod(sheetId: string, name: string, lock: boolean) {
  return useMutation({
    mutationFn: () => postJson<Period>(`${periodsPath(sheetId)}/${encodeURIComponent(name)}/${lock ? 'lock' : 'unlock'}`, {}),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) });
    },
  });
}

/** Roll the fiscal year FY<year> over: make the next fiscal year's twelve periods and carry each
 *  person's open figure at the old year's end into the new year's first period. Only a steward may
 *  (403); a year that is not yyyy (400) or one with no periods (409) is refused. Reports how many
 *  periods were made. */
export function useRollover(sheetId: string) {
  return useMutation({
    mutationFn: (year: string) => postJson<{ made: number }>(`${periodsPath(sheetId)}/rollover`, { year }),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) });
    },
  });
}

/** Undo the sheet's last rollover: its generated periods are removed and the opening balances it set
 *  taken back. Only the steward who made it, on the sheet-today it was made, and only while no
 *  claim belongs to a period it generated; otherwise refused (403/409). */
export function useUndoRollover(sheetId: string) {
  return useMutation({
    mutationFn: () => postJson<void>(`${periodsPath(sheetId)}/rollover/undo`, {}),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) });
    },
  });
}
