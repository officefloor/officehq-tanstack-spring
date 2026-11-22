import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { sheetKey } from '../session/session';

/** Query key for the sheet's plans; under sheetKey, so a re-load re-reads it. */
export const plansKey = (sheet: string) => [...sheetKey(sheet), 'plans'] as const;

export const sheetPath = (sheet: string) => `/api/sheets/${encodeURIComponent(sheet)}`;
export const personPlansPath = (sheet: string, personId: number) => `${sheetPath(sheet)}/people/${personId}/plans`;
export const generatePath = (sheet: string) => `${sheetPath(sheet)}/plans/generate`;
export const planAmountPath = (sheet: string, planId: number) => `${sheetPath(sheet)}/plans/${planId}/amount`;
export const planPausePath = (sheet: string, planId: number, on: boolean) =>
  `${sheetPath(sheet)}/plans/${planId}/${on ? 'pause' : 'resume'}`;

/** A plan with how many claims it has made so far. */
export type Plan = {
  id: number;
  personId: number;
  amount: string;
  start: string;
  /** Every N days; null for a monthly plan. */
  every: number | null;
  /** The day of the month (1 to 31) of a monthly plan; null for an every-N-days plan. */
  day: number | null;
  end: string;
  generated: number;
  /** The first five plan dates after the sheet's today and on or before the end, comma and space separated. */
  nextDates: string;
  /** Whether the plan is paused (not resumed since): its dates from the pause day on are skipped. */
  paused: boolean;
  /** The plan's amount changes, oldest first, each as `<date> amount=<amount>`. */
  changes: string[];
  /** The descendant sheet the plan's claims are made on (for the person of the same name there); null for this sheet. */
  sheet: string | null;
};

/** The sheet's plans, in the order added. */
export function usePlans(sheet: string) {
  return useQuery({
    queryKey: plansKey(sheet),
    queryFn: () => getJson<Plan[]>(`${sheetPath(sheet)}/plans`),
  });
}
