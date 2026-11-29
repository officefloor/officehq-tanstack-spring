import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** A person's plan: an amount with two decimals, a start date, every N days or (monthly) a day of the month — the
 *  other null — and an end date, with how many claims it has made so far and its next dates: the first five plan
 *  dates after the sheet's today and on or before the end, those a pause skips left out (a plan date on or after the
 *  day it was paused and before the day it was resumed). */
export type Plan = {
  id: number;
  personId: number;
  amount: string;
  start: string;
  every: number | null;
  day: number | null;
  end: string;
  generated: number;
  nextDates: string[];
  /** Paused and not yet resumed. */
  paused: boolean;
  /** Its amount changes, oldest first: the sheet's today when made and the new amount with two decimals. */
  changes: { date: string; amount: string }[];
  /** The descendant sheet its claims are generated on (for the person of the same name); null: this sheet. */
  sheet: string | null;
};

/** Under ['sheet', id], so loading the sheet re-reads it from the store. */
export const plansKey = (sheet: string) => ['sheet', sheet, 'plans'] as const;

/** The sheet's plans, in the order they were added. */
export function usePlans(sheet: string) {
  return useQuery({
    queryKey: plansKey(sheet),
    queryFn: () => getJson<Plan[]>(`/api/sheets/${encodeURIComponent(sheet)}/plans`),
  });
}
