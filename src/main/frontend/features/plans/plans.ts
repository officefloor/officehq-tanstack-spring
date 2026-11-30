import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useSubmitMutation } from '../../api/useSubmitMutation';
import { getJson, postJson } from '../../api/http';
import { useCurrentUser } from '../session/session';

/** A person's plan: an amount every N days (or monthly on a day of the month) from a start to an end,
 *  with how many claims it has made and its next dates. */
export type Plan = {
  id: number;
  personId: number;
  amount: string;
  start: string;
  every: number | null;
  end: string;
  generated: number;
  day: number | null;
  /** The next (up to five) plan dates after the sheet's today and on or before the end. */
  nextDates: string[];
};

export type PlanFields = { amount: string; start: string; every: string; day: string; end: string };

const sheetPath = (sheet: string) => `/api/sheets/${encodeURIComponent(sheet)}`;

/** The sheet's plans, in the order they were added. */
export function usePlans(sheet: string) {
  return useQuery({
    queryKey: ['plans', sheet],
    queryFn: () => getJson<Plan[]>(`${sheetPath(sheet)}/plans`),
  });
}

/** Add a plan for the person; a bad amount or interval, or an end before the start, is refused. */
export function useAddPlan(sheet: string, personId: number) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: (f: PlanFields) => postJson<Plan>(`${sheetPath(sheet)}/people/${personId}/plans`, { user, ...f }),
    onSuccess: () => client.invalidateQueries({ queryKey: ['plans', sheet] }),
  });
}

/** Generate the plans' DRAFT claims: how many were made. */
export function useGeneratePlans(sheet: string) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: () => postJson<{ made: number }>(`${sheetPath(sheet)}/plans/generate`, { user }),
    onSuccess: () =>
      Promise.all([
        client.invalidateQueries({ queryKey: ['plans', sheet] }),
        client.invalidateQueries({ queryKey: ['people', sheet] }),
        client.invalidateQueries({ queryKey: ['claims', sheet] }),
      ]),
  });
}
