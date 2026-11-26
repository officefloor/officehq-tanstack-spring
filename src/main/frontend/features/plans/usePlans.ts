import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** A person's plan: an amount (two decimals), every N days from the start up to the end, and how many claims it has made. */
export type PlanView = {
  id: number;
  personId: number;
  amount: string;
  start: string;
  every: number;
  end: string;
  generated: number;
};

export const plansKey = (sheetId: string) => ['sheet', sheetId, 'plans'] as const;

// The sheet's plans, in the order they were added. Keyed under the sheet, so re-loading it re-reads them.
export function usePlans(sheetId: string) {
  return useQuery({
    queryKey: plansKey(sheetId),
    queryFn: () => getJson<PlanView[]>(`/api/sheets/${encodeURIComponent(sheetId)}/plans`),
  });
}
