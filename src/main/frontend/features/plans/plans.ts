import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { sheetKey } from '../session/session';

/** Query key for the sheet's plans; under sheetKey, so a re-load re-reads it. */
export const plansKey = (sheet: string) => [...sheetKey(sheet), 'plans'] as const;

export const sheetPath = (sheet: string) => `/api/sheets/${encodeURIComponent(sheet)}`;
export const personPlansPath = (sheet: string, personId: number) => `${sheetPath(sheet)}/people/${personId}/plans`;
export const generatePath = (sheet: string) => `${sheetPath(sheet)}/plans/generate`;

/** A plan with how many claims it has made so far. */
export type Plan = {
  id: number;
  personId: number;
  amount: string;
  start: string;
  every: number;
  end: string;
  generated: number;
};

/** The sheet's plans, in the order added. */
export function usePlans(sheet: string) {
  return useQuery({
    queryKey: plansKey(sheet),
    queryFn: () => getJson<Plan[]>(`${sheetPath(sheet)}/plans`),
  });
}
