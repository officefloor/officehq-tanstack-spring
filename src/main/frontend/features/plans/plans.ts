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
  /** Whether the plan is paused now (its dates from the pause on are skipped until it is resumed). */
  paused: boolean;
  /** The plan's amount changes, oldest first: the day each was made and the new amount. */
  changes: { on: string; amount: string }[];
  /** The descendant sheet its claims are generated on (for the person of the same name), or null. */
  sheet: string | null;
};

export type PlanFields = { amount: string; start: string; every: string; day: string; end: string; sheet: string };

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

/** Pause (true) or resume (false) the plan on the sheet's today; pausing a paused plan, or resuming a
 *  running one, is refused. */
export function usePausePlan(sheet: string, planId: number) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: (on: boolean) =>
      postJson<Plan>(`${sheetPath(sheet)}/plans/${planId}/${on ? 'pause' : 'resume'}`, { user }),
    onSuccess: () => client.invalidateQueries({ queryKey: ['plans', sheet] }),
  });
}

/** Change the plan's amount on the sheet's today: claims generated from then on take it, and so do the
 *  DRAFT claims it already generated (each edited as the claim form edits it). A bad amount is refused. */
export function useChangePlanAmount(sheet: string, planId: number) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: (amount: string) => postJson<Plan>(`${sheetPath(sheet)}/plans/${planId}/amount`, { user, amount }),
    onSuccess: () =>
      Promise.all([
        client.invalidateQueries({ queryKey: ['plans', sheet] }),
        client.invalidateQueries({ queryKey: ['people', sheet] }),
        client.invalidateQueries({ queryKey: ['claims'] }),
      ]),
  });
}
