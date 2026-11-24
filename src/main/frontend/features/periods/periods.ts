import { useQuery } from '@tanstack/react-query';
import { asUser, getJson, postJson } from '../../api/http';
import { useCurrentUser } from '../session/session';
import { sheetKey } from '../sheet/sheet';

/** A sheet's period as the store holds it: a name unique on the sheet, and a from and to date
 *  (YYYY-MM-DD), both inclusive. Periods never overlap. */
export type Period = { id: number; name: string; from: string; to: string };
/** What the period form submits; a blank from-date takes the sheet's today (decided by the server). */
export type PeriodInput = { name: string; from: string; to: string };

/** Under the sheet's key, so loading the sheet re-reads its periods. */
export const periodsKey = (sheetId: string) => [...sheetKey(sheetId), 'periods'] as const;

const base = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}/periods`;

export function addPeriod(sheetId: string, p: PeriodInput, user: string): Promise<Period> {
  const blank = (v: string) => (v.trim() === '' ? null : v.trim());
  return postJson<Period>(base(sheetId), { name: p.name, from: blank(p.from), to: blank(p.to) }, asUser(user));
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
