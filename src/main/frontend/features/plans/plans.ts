import { useQuery } from '@tanstack/react-query';
import { asUser, getJson, postJson } from '../../api/http';
import { useCurrentUser } from '../session/session';
import { sheetKey } from '../sheet/sheet';

/** A person's plan: a claim of the amount on the start date, then every `every` days, up to the end
 *  (dates YYYY-MM-DD); `generated` is how many claims it has made so far. */
export type Plan = { id: number; personId: number; amount: string; start: string; every: number; end: string; generated: number };

export type PlanInput = { amount: string; start: string; every: string; end: string };

/** Under the sheet's key, so loading the sheet re-reads its plans. */
export const plansKey = (sheetId: string) => [...sheetKey(sheetId), 'plans'] as const;

const base = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}`;

const blankNull = (v: string) => (v.trim() === '' ? null : v.trim());

/** Adds a plan for the person; the server refuses a bad amount or interval, or an end before the start. */
export function addPlan(sheetId: string, personId: number, p: PlanInput, user: string): Promise<Plan> {
  return postJson<Plan>(`${base(sheetId)}/people/${personId}/plans`,
    { amount: blankNull(p.amount), start: blankNull(p.start), every: blankNull(p.every), end: blankNull(p.end) },
    asUser(user));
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
