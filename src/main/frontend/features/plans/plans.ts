import { useQuery } from '@tanstack/react-query';
import { asUser, getJson, postJson } from '../../api/http';
import { useCurrentUser } from '../session/session';
import { sheetKey } from '../sheet/sheet';

/** A person's plan: a claim of the amount on the start date, then every `every` days, up to the end
 *  (dates YYYY-MM-DD); or, monthly, on day `day` of each month from the start's month (a day beyond
 *  the month's length on its last day, dates before the start left out). Exactly one of `every` and
 *  `day` is set. `paused` is whether it is paused now (a plan date in a pause is skipped). `generated` is how many claims it has made so far; `nextDates` the first five plan dates after
 *  the sheet's today and on or before the end. */
export type Plan = {
  id: number; personId: number; amount: string; start: string; every: number | null; day: number | null;
  end: string; generated: number; nextDates: string[]; paused: boolean; changes: PlanChange[];
  /** The descendant sheet the plan's claims are made on; null for this sheet. */
  sheet: string | null;
};

/** A change of a plan's amount, oldest first: the day it was made and the new amount. */
export type PlanChange = { on: string; amount: string };

export type PlanInput = { amount: string; start: string; every: string; day: string; end: string; sheet: string };

/** Under the sheet's key, so loading the sheet re-reads its plans. */
export const plansKey = (sheetId: string) => [...sheetKey(sheetId), 'plans'] as const;

const base = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}`;

const blankNull = (v: string) => (v.trim() === '' ? null : v.trim());

/** Adds a plan for the person; the server refuses a bad amount, interval or day, neither or both of
 *  an interval and a day, an end before the start, or a sheet that is not a descendant. */
export function addPlan(sheetId: string, personId: number, p: PlanInput, user: string): Promise<Plan> {
  return postJson<Plan>(`${base(sheetId)}/people/${personId}/plans`,
    { amount: blankNull(p.amount), start: blankNull(p.start), every: blankNull(p.every), day: blankNull(p.day), end: blankNull(p.end), sheet: blankNull(p.sheet) },
    asUser(user));
}

/** Pauses (on) or resumes (off) the plan as of the sheet's today; the server refuses pausing a
 *  paused plan or resuming a running one. */
export function pausePlan(sheetId: string, planId: number, on: boolean, user: string): Promise<Plan> {
  return postJson<Plan>(`${base(sheetId)}/plans/${planId}/${on ? 'pause' : 'resume'}`, {}, asUser(user));
}

/** Changes the plan's amount as of the sheet's today (claims already made keep theirs); the server
 *  refuses a bad amount. */
export function changePlanAmount(sheetId: string, planId: number, amount: string, user: string): Promise<Plan> {
  return postJson<Plan>(`${base(sheetId)}/plans/${planId}/amount`, { amount: blankNull(amount) }, asUser(user));
}

/** Makes the DRAFT claims the sheet's plans call for so far: how many were made. */
export function generatePlans(sheetId: string, user: string): Promise<{ made: number }> {
  return postJson<{ made: number }>(`${base(sheetId)}/plans/generate`, {}, asUser(user));
}

/** The sheet's plans, in the order they were added. */
export function usePlans(sheetId: string) {
  const [user] = useCurrentUser();
  return useQuery({
    queryKey: plansKey(sheetId),
    queryFn: () => getJson<Plan[]>(`${base(sheetId)}/plans`, asUser(user)),
    enabled: sheetId !== '' && user !== '',
  });
}
