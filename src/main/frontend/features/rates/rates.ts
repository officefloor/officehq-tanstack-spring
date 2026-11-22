import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { sheetKey } from '../session/session';
import type { Grade } from '../people/people';

/**
 * A grade's rate from a date through a date; a null from applies from the beginning of time, a null to has no end.
 * The pct is the newest version (the one in force); version is how many versions the rate has.
 */
export type Rate = { grade: Grade; from: string | null; to: string | null; pct: string; version: number };

/**
 * Every rate of the sheet, the percent of each grade in force on the sheet's today, and the rate
 * calendar: for each grade, the percent in force on the first of each month of today's calendar
 * year, keyed "YYYY-MM" in month order (null when none).
 */
export type Rates = {
  rates: Rate[];
  current: Partial<Record<Grade, string>>;
  calendar: Partial<Record<Grade, Record<string, string | null>>>;
};

/** Query key for the sheet's rates; under sheetKey, so a re-load re-reads it. */
export const ratesKey = (sheet: string) => [...sheetKey(sheet), 'rates'] as const;

export const ratesPath = (sheet: string) => `/api/sheets/${encodeURIComponent(sheet)}/rates`;

/** The sheet's rates, and those in force on its today. */
export function useRates(sheet: string) {
  return useQuery({
    queryKey: ratesKey(sheet),
    queryFn: () => getJson<Rates>(ratesPath(sheet)),
  });
}

/** A rate as entered: a percent of 0 or more, with up to two decimals. */
export const PCT = /^\d{1,5}(\.\d{1,2})?$/;

/** A from-date as entered: YYYY-MM-DD, a real day. */
export function validDate(s: string): boolean {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(s)) return false;
  const [y, m, d] = s.split('-').map(Number);
  const dt = new Date(Date.UTC(y, m - 1, d));
  return dt.getUTCFullYear() === y && dt.getUTCMonth() === m - 1 && dt.getUTCDate() === d;
}
