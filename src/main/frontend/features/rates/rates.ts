import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { sheetKey } from '../session/session';
import type { Grade } from '../people/people';

export type Rate = { grade: Grade; pct: string };

/** Query key for the sheet's rates; under sheetKey, so a re-load re-reads it. */
export const ratesKey = (sheet: string) => [...sheetKey(sheet), 'rates'] as const;

export const ratesPath = (sheet: string) => `/api/sheets/${encodeURIComponent(sheet)}/rates`;

/** The sheet's rate for each grade that has one. */
export function useRates(sheet: string) {
  return useQuery({
    queryKey: ratesKey(sheet),
    queryFn: () => getJson<Rate[]>(ratesPath(sheet)),
  });
}

/** A rate as entered: a percent of 0 or more, with up to two decimals. */
export const PCT = /^\d{1,5}(\.\d{1,2})?$/;
