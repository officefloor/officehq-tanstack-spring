import { useMutation, useQuery } from '@tanstack/react-query';
import { getJson, postJson } from '../../api/http';
import { queryClient } from '../../query/queryClient';

/** A period as the server reports it: a name unique on the sheet, from and to a date (yyyy-mm-dd), inclusive. */
export type Period = { id: number; name: string; from: string; to: string };
/** The period form: a blank from-date is the sheet's today. */
export type PeriodInput = { name: string; from: string; to: string };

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
