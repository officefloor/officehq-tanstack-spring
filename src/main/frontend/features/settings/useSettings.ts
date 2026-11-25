import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { hundredths } from '../rates/useRates';

/**
 * The sheet's settings: the clerk limit is a two-decimal string, or null for no limit; the floor
 * (a claim's live due is at least it) is a two-decimal string; the terms are a whole number of
 * days (a claim's due-by is its date plus them).
 */
export type Settings = { clerkLimit: string | null; floor: string; terms: number };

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
