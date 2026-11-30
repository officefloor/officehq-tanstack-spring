import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useSubmitMutation } from '../../api/useSubmitMutation';
import { getJson, postJson } from '../../api/http';
import { useCurrentUser } from '../session/session';

/** A holiday on the sheet: its date (YYYY-MM-DD). */
export type Holiday = { date: string };

const holidaysPath = (sheet: string) => `/api/sheets/${encodeURIComponent(sheet)}/holidays`;

/** The sheet's holidays, by date. */
export function useHolidays(sheet: string) {
  return useQuery({
    queryKey: ['holidays', sheet],
    queryFn: () => getJson<Holiday[]>(holidaysPath(sheet)),
  });
}

/** Add a holiday to the sheet; a date already on the list is refused. */
export function useAddHoliday(sheet: string) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: (date: string) => postJson<Holiday>(holidaysPath(sheet), { user, date }),
    onSuccess: () => client.invalidateQueries({ queryKey: ['holidays', sheet] }),
  });
}
