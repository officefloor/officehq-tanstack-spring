import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** One grade and whether it is retired on the sheet. */
export type Grade = { grade: string; retired: boolean };

/** The query key for the sheet's grades; loading the sheet resets everything under ['sheet', id]. */
export const gradesKey = (sheetId: string) => ['sheet', sheetId, 'grades'] as const;

/** Every grade, in order, each with whether it is retired. */
export function useGrades(sheetId: string) {
  return useQuery({
    queryKey: gradesKey(sheetId),
    queryFn: () => getJson<Grade[]>(`/api/sheets/${encodeURIComponent(sheetId)}/grades`),
  });
}

/** The grades every sheet starts with; shown until the sheet's own list is read. */
export const BASE_GRADES = ['A', 'B', 'C'] as const;

/** Every grade code on the sheet, in order: A, B and C, then those added. */
export function useGradeCodes(sheetId: string): readonly string[] {
  const grades = useGrades(sheetId).data;
  return grades ? grades.map((g) => g.grade) : BASE_GRADES;
}
