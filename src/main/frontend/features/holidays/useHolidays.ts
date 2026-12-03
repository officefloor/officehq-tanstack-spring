import { useMutation, useQuery } from '@tanstack/react-query';
import { getJson, postJson } from '../../api/http';
import { queryClient } from '../../query/queryClient';

/** A holiday on the sheet: a date (yyyy-mm-dd), each at most once. */
export type Holiday = { date: string };

const holidaysPath = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}/holidays`;
const holidaysKey = (sheetId: string) => ['sheet', sheetId, 'holidays'];

/** The sheet's holidays, earliest first, under ['sheet', id, 'holidays']. */
export function useHolidays(sheetId: string) {
  return useQuery({ queryKey: holidaysKey(sheetId), queryFn: () => getJson<Holiday[]>(holidaysPath(sheetId)) });
}

/** Add a holiday; a bad date (400) or one already on the list (409) is refused. */
export function useAddHoliday(sheetId: string) {
  return useMutation({
    mutationFn: (date: string) => postJson<Holiday>(holidaysPath(sheetId), { date }),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: holidaysKey(sheetId) });
    },
  });
}
