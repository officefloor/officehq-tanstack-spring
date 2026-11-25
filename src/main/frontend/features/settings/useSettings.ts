import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** The sheet's settings; the clerk limit is a two-decimal string, or null for no limit. */
export type Settings = { clerkLimit: string | null };

export const settingsKey = (sheetId: string) => ['sheet', sheetId, 'settings'] as const;

export function useSettings(sheetId: string) {
  return useQuery({
    queryKey: settingsKey(sheetId),
    queryFn: () => getJson<Settings>(`/api/sheets/${encodeURIComponent(sheetId)}/settings`),
  });
}
