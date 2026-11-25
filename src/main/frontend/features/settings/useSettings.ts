import { useMemo } from 'react';
import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { hundredths } from '../rates/useRates';

/**
 * The sheet's settings: the clerk limit is a two-decimal string, or null for no limit; the floor
 * (a claim's live due is at least it) is a two-decimal string; the terms are a whole number of
 * days (a claim's due-by is its date plus them); the late percent (an overdue claim's due gains it,
 * of its figure, per full 30 days overdue) is a two-decimal string.
 */
export type Settings = {
  clerkLimit: string | null; floor: string; terms: number; latePct: string;
  /** The rounding policy date (yyyy-mm-dd); null: none set, the sheet's today is the policy date. */
  policyDate: string | null;
  /** Period numbering from (yyyy-mm-dd); null: off. */
  periodNumberingFrom: string | null;
  /** Each grade's own terms, in days; null: the grade uses the sheet's terms. */
  gradeTerms: Partial<Record<string, number | null>>;
  /** The cap on a person's due-total, a two-decimal string; null: no cap. */
  cap: string | null;
};

export const settingsKey = (sheetId: string) => ['sheet', sheetId, 'settings'] as const;

/** A new sheet's floor, until its settings are read. */
const DEFAULT_FLOOR = '1.00';

export function useSettings(sheetId: string) {
  return useQuery({
    queryKey: settingsKey(sheetId),
    queryFn: () => getJson<Settings>(`/api/sheets/${encodeURIComponent(sheetId)}/settings`),
  });
}

/** The sheet's floor in hundredths. */
export function useFloor(sheetId: string): bigint {
  return hundredths(useSettings(sheetId).data?.floor ?? DEFAULT_FLOOR);
}

/** A new sheet's terms, until its settings are read. */
const DEFAULT_TERMS = 14;

/** The sheet's terms, in days. */
export function useTerms(sheetId: string): number {
  return useSettings(sheetId).data?.terms ?? DEFAULT_TERMS;
}

/** A new sheet's late percent, until its settings are read. */
const DEFAULT_LATE_PCT = '0.00';

/** The sheet's late percent, in hundredths. */
export function useLatePct(sheetId: string): bigint {
  return hundredths(useSettings(sheetId).data?.latePct ?? DEFAULT_LATE_PCT);
}

/** The sheet's rounding policy date; undefined when none is set (its today is the policy date). */
export function usePolicyDate(sheetId: string): string | undefined {
  return useSettings(sheetId).data?.policyDate ?? undefined;
}

/** The sheet's cap on a due-total, in hundredths; undefined when there is none. */
export function useCap(sheetId: string): bigint | undefined {
  const cap = useSettings(sheetId).data?.cap;
  return cap === null || cap === undefined ? undefined : hundredths(cap);
}

/**
 * What a claim's late charge and rounding depend on: today, the late percent and policy date (a
 * claim's due-by is its own); and the cap a due-total is held to.
 */
export function useLate(sheetId: string, today: string | undefined) {
  const pct = useLatePct(sheetId);
  const policyDate = usePolicyDate(sheetId);
  const cap = useCap(sheetId);
  return useMemo(() => ({ today, pct, policyDate, cap }), [today, pct, policyDate, cap]);
}
