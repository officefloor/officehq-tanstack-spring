import { useMutation, useQuery } from '@tanstack/react-query';
import { getJson, postJson } from '../../api/http';
import { queryClient } from '../../query/queryClient';

/** A grade of the sheet and whether it is retired. */
export type Grade = { grade: string; retired: boolean };

const gradesPath = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}/grades`;
const gradesKey = (sheetId: string) => ['sheet', sheetId, 'grades'];

/** The sheet's grades, under ['sheet', id, 'grades']. */
export function useGrades(sheetId: string) {
  return useQuery({ queryKey: gradesKey(sheetId), queryFn: () => getJson<Grade[]>(gradesPath(sheetId)) });
}

/** The sheet's grade codes in order (A, B, C, then those added); A, B and C until loaded. */
export function useGradeCodes(sheetId: string): string[] {
  const grades = useGrades(sheetId).data;
  return grades ? grades.map((g) => g.grade) : BASE_GRADES;
}

const BASE_GRADES = ['A', 'B', 'C'];

/** Add a grade: not one to three capital letters (400) or already a grade (409) is refused.
 *  Every grade select, the summary and the rates list the new grade at once. */
export function useAddGrade(sheetId: string) {
  return useMutation({
    mutationFn: (grade: string) => postJson<Grade[]>(gradesPath(sheetId), { grade }),
    onSuccess: async (grades) => {
      queryClient.setQueryData(gradesKey(sheetId), grades);
      await queryClient.invalidateQueries({ queryKey: gradesKey(sheetId) });
    },
  });
}

/** Retire a grade; one not on the sheet (400) or already retired (409) is refused. */
export function useRetireGrade(sheetId: string) {
  return useMutation({
    mutationFn: (grade: string) => postJson<Grade[]>(`${gradesPath(sheetId)}/retire`, { grade }),
    onSuccess: async (grades) => {
      queryClient.setQueryData(gradesKey(sheetId), grades);
      await queryClient.invalidateQueries({ queryKey: gradesKey(sheetId) });
    },
  });
}

export type GradeMergeResult = { from: string; into: string; changed: number };

/** A steward merges a grade into another: everyone whose grade in force today is the merged grade
 *  is given the other from the sheet's today. Not a steward (403) or the same grade twice (409) is
 *  refused. Every figure under the sheet may move, so it is all fetched afresh. */
export function useMergeGrade(sheetId: string) {
  return useMutation({
    mutationFn: (req: { from: string; into: string }) =>
      postJson<GradeMergeResult>(`${gradesPath(sheetId)}/merge`, req),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });
}
