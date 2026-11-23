import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** A person's plan: a DRAFT claim of `amount` on `start` and every `every` days after, up to
 *  `end` (yyyy-mm-dd); `generated` is how many claims it has made so far. */
export type Plan = { id: number; personId: number; amount: string; start: string; every: number; end: string;
  generated: number };

/** The query key for the sheet's plans; loading the sheet resets everything under ['sheet', id]. */
export const plansKey = (sheetId: string) => ['sheet', sheetId, 'plans'] as const;

/** The sheet's plans, in the order they were added. */
export function usePlans(sheetId: string) {
  return useQuery({
    queryKey: plansKey(sheetId),
    queryFn: () => getJson<Plan[]>(`/api/sheets/${encodeURIComponent(sheetId)}/plans`),
  });
}
