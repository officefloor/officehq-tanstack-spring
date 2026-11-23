import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** A person's plan: a DRAFT claim of `amount` on `start` and every `every` days after, or (a
 *  monthly plan, `every` null) on day `day` of every month from the start's month, up to `end`
 *  (yyyy-mm-dd); `generated` is how many claims it has made so far;
 *  `nextDates` its first five dates after the sheet's today and on or before the end, leaving out
 *  those a pause skips (a pause covers its pause day up to the day before it was resumed);
 *  `paused` whether it is paused now; `changes` its amount changes, oldest first, as
 *  "<date> amount=<amount>" (the new amount applies to claims generated from then on). */
export type Plan = { id: number; personId: number; amount: string; start: string; every: number | null; day: number | null;
  end: string;
  /** The descendant sheet the plan's claims are made on (for the person of the same name), or null. */
  sheet: string | null;
  generated: number;
  nextDates: string[];
  paused: boolean;
  changes: string[] };

/** The query key for the sheet's plans; loading the sheet resets everything under ['sheet', id]. */
export const plansKey = (sheetId: string) => ['sheet', sheetId, 'plans'] as const;

/** The sheet's plans, in the order they were added. */
export function usePlans(sheetId: string) {
  return useQuery({
    queryKey: plansKey(sheetId),
    queryFn: () => getJson<Plan[]>(`/api/sheets/${encodeURIComponent(sheetId)}/plans`),
  });
}
