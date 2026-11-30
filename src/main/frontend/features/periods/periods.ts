import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useSubmitMutation } from '../../api/useSubmitMutation';
import { getJson, postJson } from '../../api/http';
import { useCurrentUser } from '../session/session';

/** A period: its name (unique on the sheet) and its from and to dates (YYYY-MM-DD), both inclusive. */
export type Period = { id: number; name: string; from: string; to: string;
  /** Whether the period is closed: no claim dated inside it can change. */
  closed: boolean;
  /** The due-total fixed when the period was closed (two decimals); null while open. */
  closedTotal: string | null };
/** A period as entered: a blank from-date is the sheet's today. */
export type PeriodFields = { name: string; from: string; to: string };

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

/** The period whose dates contain the date (YYYY-MM-DD), or undefined when none does. */
export function periodOf(periods: Period[] | undefined, date: string): Period | undefined {
  return periods?.find((p) => p.from <= date && date <= p.to);
}
