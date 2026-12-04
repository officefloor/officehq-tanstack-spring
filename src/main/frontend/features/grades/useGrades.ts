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
