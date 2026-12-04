import { useMutation, useQuery } from '@tanstack/react-query';
import { getJson, postJson } from '../../api/http';
import { queryClient } from '../../query/queryClient';

/** A person's plan: an amount (two decimals), start and end dates (yyyy-MM-dd), every N days or
 *  (monthly) a day of the month — the other null — and how many claims it has made so far. */
export type Plan = {
  id: number;
  personId: number;
  amount: string;
  start: string;
  every: number | null;
  day: number | null;
  end: string;
  generated: number;
  /** The next five (at most) plan dates after the sheet's today, comma and space separated. */
  nextDates: string;
  /** Whether the plan is paused now. */
  paused: boolean;
  /** The changes of the plan's amount, oldest first: the date (yyyy-MM-dd) and the new amount. */
  changes: { date: string; amount: string }[];
};
/** The plan form; `sheet` names one of the sheet's descendants to make the claims on (blank: this sheet). */
export type PlanInput = { amount: string; start: string; every: string; day: string; end: string; sheet: string };

const sheetPath = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}`;
const plansKey = (sheetId: string) => ['sheet', sheetId, 'plans'];

/** The sheet's plans, in the order they were added, under ['sheet', id, 'plans']. */
export function usePlans(sheetId: string) {
  return useQuery({ queryKey: plansKey(sheetId), queryFn: () => getJson<Plan[]>(`${sheetPath(sheetId)}/plans`) });
}

/** Add a plan to a person; a bad amount or interval, or an end before the start, is refused (400). */
export function useAddPlan(sheetId: string, personId: number) {
  return useMutation({
    mutationFn: (input: PlanInput) => postJson<Plan>(`${sheetPath(sheetId)}/people/${personId}/plans`, input),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: plansKey(sheetId) });
    },
  });
}

/** Make the DRAFT claims every plan on the sheet is due by its today: how many were made. The
 *  claims (and everything figured from them) change, so the whole sheet is re-read. */
export function useGeneratePlans(sheetId: string) {
  return useMutation({
    mutationFn: () => postJson<{ made: number }>(`${sheetPath(sheetId)}/plans/generate`, {}),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });
}

/** Pause (true) or resume (false) a plan from the sheet's today; pausing a paused plan or resuming a
 *  running one is refused (409). Its next dates change, so the plans are re-read. */
export function usePausePlan(sheetId: string, planId: number) {
  return useMutation({
    mutationFn: (pause: boolean) =>
      postJson<Plan>(`${sheetPath(sheetId)}/plans/${planId}/${pause ? 'pause' : 'resume'}`, {}),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: plansKey(sheetId) });
    },
  });
}

/** Change a plan's amount from the sheet's today; a bad amount is refused (400). The claims
 *  generated from then on are of the new amount, and those it generated that are still DRAFT are
 *  edited to it, so the whole sheet is re-read. */
export function useChangePlanAmount(sheetId: string, planId: number) {
  return useMutation({
    mutationFn: (amount: string) => postJson<Plan>(`${sheetPath(sheetId)}/plans/${planId}/amount`, { amount }),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });
}
