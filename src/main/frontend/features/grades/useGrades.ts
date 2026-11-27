import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { GRADES } from '../people/usePeople';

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

/** The sheet's grade codes, in order: A, B and C, then those added (A, B and C until they are read). */
export function useGradeCodes(sheetId: string): string[] {
  const grades = useGrades(sheetId);
  return grades.data ? grades.data.map((g) => g.grade) : GRADES;
}
