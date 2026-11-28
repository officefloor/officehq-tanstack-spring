import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { useCurrentSheet } from '../session/session';

// People's plans: an amount claimed on every plan date (the start, then every N days; or monthly on a
// day of the month) up to the end,
// each with how many claims it has made so far, its next five plan dates after the sheet's today
// (dates a pause skips left out), whether it is paused, its amount changes, oldest first, and the
// descendant sheet its claims are made on (none: its own). Kept under ['sheet', id].

export type PlanRow = {
  id: number;
  personId: number;
  amount: string;
  start: string;
  every: number | null;
  day: number | null;
  end: string;
  generated: number;
  nextDates: string[];
  paused: boolean;
  changes: { date: string; amount: string }[];
  sheet: string | null;
};

export const plansKey = (sheet: string) => ['sheet', sheet, 'plans'] as const;

export function usePlans() {
  const [sheet] = useCurrentSheet();
  return useQuery({
    queryKey: plansKey(sheet),
    queryFn: () => getJson<PlanRow[]>(`/api/sheets/${encodeURIComponent(sheet)}/plans`),
    enabled: sheet !== '',
  });
}
