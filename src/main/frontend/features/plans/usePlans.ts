import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/**
 * A person's plan: `amount` on `start`, then every `every` days, up to `end`; or monthly on day `day`
 * of every month from the start's month (a day beyond the month's length on its last day), dates
 * before the start left out. `generated` claims made so far; `nextDates` its next dates.
 */
export type Plan = {
  id: number;
  personId: number;
  amount: string;
  start: string;
  every: number | null;
  day: number | null;
  end: string;
  /** The descendant sheet whose same-named person gets the plan's claims, or null for this person. */
  sheet: string | null;
  generated: number;
  /** The first five plan dates after the sheet's today and on or before the end, comma and space separated. */
  nextDates: string;
  /** Whether the plan is paused now (its dates from the day it was paused are skipped until resumed). */
  paused: boolean;
  /** The changes of the plan's amount, oldest first: the sheet's today when made and the new amount. */
  changes: { date: string; amount: string }[];
};

export const plansKey = (sheetId: string) => ['sheet', sheetId, 'plans'] as const;

/** Every plan on the sheet, in the order they were added. */
export function usePlans(sheetId: string) {
  return useQuery({
    queryKey: plansKey(sheetId),
    queryFn: () => getJson<Plan[]>(`/api/sheets/${encodeURIComponent(sheetId)}/plans`),
  });
}
