import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** One of the sheet's grades and whether it is retired (a retired grade cannot be chosen for a person). */
export type GradeStatusView = { grade: string; retired: boolean };

export const gradesKey = (sheetId: string) => ['sheet', sheetId, 'grades'] as const;

// The sheet's grades, each with whether it is retired. Keyed under the sheet, so re-loading the sheet
// re-reads them.
export function useGrades(sheetId: string) {
  return useQuery({
    queryKey: gradesKey(sheetId),
    queryFn: () => getJson<GradeStatusView[]>(`/api/sheets/${encodeURIComponent(sheetId)}/grades`),
  });
}
