import { useQuery } from '@tanstack/react-query';
import { getJson, postJson } from '../../api/http';
import { sheetKey } from '../sheet/sheetQuery';

/** A person's plan: a claim of the amount (two decimals) on the start date, then every N days, up
 *  to the end date; or, monthly, on a day of the month (1 to 31, a day beyond the month's length on
 *  its last day) from the start; generated is how many claims it has made so far. */
export type Plan = {
  id: number;
  personId: number;
  amount: string;
  start: string;
  every: number | null;
  day: number | null;
  end: string;
  /** The descendant sheet the plan's claims are generated on, or null for its own sheet. */
  sheet: string | null;
  generated: number;
  /** The first five plan dates after the sheet's today and on or before the end, comma separated. */
  nextDates: string;
  /** Whether the plan is paused: its dates from the day paused until resumed are skipped. */
  paused: boolean;
  /** The changes of the plan's amount, oldest first: the sheet's today each was made on, and the new amount. */
  changes: { date: string; amount: string }[];
};

// Kept under the sheet's key, so (re-)loading a sheet drops it and re-reads it from the store.
export const plansKey = (sheetId: string) => [...sheetKey(sheetId), 'plans'] as const;

const base = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}`;

/** The sheet's plans, in the order they were added. */
export function usePlans(sheetId: string, user: string, enabled = true) {
  return useQuery({
    queryKey: plansKey(sheetId),
    queryFn: () => getJson<Plan[]>(`${base(sheetId)}/plans`, user),
    enabled: enabled && sheetId !== '' && user !== '',
  });
}

/** Add a plan for a person (a blank start is the sheet's today); the server refuses (422) a bad
 *  amount, interval or day of the month, an end before the start, or a sheet (blank: none) that is
 *  not one of the sheet's descendants. */
export function addPlan(
  sheetId: string,
  personId: number,
  input: {
    amount: string;
    start: string | null;
    every: number | null;
    day: number | null;
    end: string;
    sheet: string | null;
  },
  user: string,
) {
  return postJson<Plan>(`${base(sheetId)}/people/${personId}/plans`, input, user);
}

/** Make the plans' DRAFT claims due by the sheet's today: how many were made. */
export function generatePlans(sheetId: string, user: string) {
  return postJson<{ made: number }>(`${base(sheetId)}/plans/generate`, {}, user);
}

/** Pause (true) or resume (false) a plan as of the sheet's today; the server refuses (409) pausing
 *  a paused plan or resuming a running one. */
export function pausePlan(sheetId: string, planId: number, on: boolean, user: string) {
  return postJson<Plan>(`${base(sheetId)}/plans/${planId}/${on ? 'pause' : 'resume'}`, {}, user);
}

/** Change a plan's amount for the claims generated from now on and those it generated that are
 *  still DRAFT (each edited as the claim form would; the others keep theirs); the server refuses
 *  (422) an amount that is negative or has more than two decimals, and refuses the whole change when
 *  one of those DRAFT claims cannot be edited (409/423). */
export function changePlanAmount(sheetId: string, planId: number, amount: string, user: string) {
  return postJson<Plan>(`${base(sheetId)}/plans/${planId}/amount`, { amount }, user);
}
