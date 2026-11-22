import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { sheetKey } from '../session/session';

/** A period of the sheet: a unique name, and a from and to date, both inclusive. A soft-closed period
 *  has its figures fixed while its claims can still change. */
export type Period = { id: number; name: string; from: string; to: string; closed: boolean; softClosed: boolean;
  /** The fiscal year (FY<yyyy>) the period's from-date falls in. */
  fy: string;
  /** The most OPEN or PENDING claims a person may have in the period; null for no cap. */
  cap: number | null;
  /** Whether a steward has locked the period: a locked period cannot be reopened. */
  locked: boolean };

/** Query key for the sheet's periods; under sheetKey, so a re-load re-reads it. */
export const periodsKey = (sheet: string) => [...sheetKey(sheet), 'periods'] as const;

export const periodsPath = (sheet: string) => `/api/sheets/${encodeURIComponent(sheet)}/periods`;

/** The sheet's periods, by from-date. */
export function usePeriods(sheet: string) {
  return useQuery({
    queryKey: periodsKey(sheet),
    queryFn: () => getJson<Period[]>(periodsPath(sheet)),
  });
}

/** The period whose dates contain the date (YYYY-MM-DD), if any. */
export function periodOf(periods: Period[] | undefined, date: string): Period | undefined {
  return periods?.find((p) => p.from <= date && date <= p.to);
}
