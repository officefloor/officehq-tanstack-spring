import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/**
 * A person's plan: an amount (two decimals), from the start up to the end either every N days or monthly
 * on a day of the month (the other null), and how many claims it has made.
 */
export type PlanView = {
  id: number;
  personId: number;
  amount: string;
  start: string;
  every: number | null;
  day: number | null;
  end: string;
  // The descendant sheet its claims are made on (null: this sheet).
  sheet?: string | null;
  generated: number;
  // The first five plan dates after the sheet's today and on or before the end.
  nextDates: string[];
  // Paused and not resumed yet: its dates from the pause on are skipped.
  paused: boolean;
  // The plan's amount changes, oldest first: the day (the sheet's today) and the new amount.
  changes: { date: string; amount: string }[];
};

export const plansKey = (sheetId: string) => ['sheet', sheetId, 'plans'] as const;

// The sheet's plans, in the order they were added. Keyed under the sheet, so re-loading it re-reads them.
export function usePlans(sheetId: string) {
  return useQuery({
    queryKey: plansKey(sheetId),
    queryFn: () => getJson<PlanView[]>(`/api/sheets/${encodeURIComponent(sheetId)}/plans`),
  });
}
