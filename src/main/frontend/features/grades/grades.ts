import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useSubmitMutation } from '../../api/useSubmitMutation';
import { getJson, postJson } from '../../api/http';
import { sheetData, useCurrentUser } from '../session/session';

/** A grade on the sheet and whether it is retired (people on it keep it; no one can be given it). */
export type Grade = { grade: string; retired: boolean };

const gradesPath = (sheet: string) => `/api/sheets/${encodeURIComponent(sheet)}/grades`;

/** The sheet's grades, A to C, each with whether it is retired. */
export function useGrades(sheet: string) {
  return useQuery({
    queryKey: ['grades', sheet],
    queryFn: () => getJson<Grade[]>(gradesPath(sheet)),
  });
}

/** Retire a grade; one already retired is refused. */
export function useRetireGrade(sheet: string) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: (grade: string) => postJson<Grade>(`${gradesPath(sheet)}/retire`, { user, grade }),
    onSuccess: () => client.invalidateQueries({ queryKey: ['grades', sheet] }),
  });
}

/** A grade merge done: the grades and how many people were moved. */
export type GradeMerge = { from: string; into: string; moved: number };

/** A steward merges a grade into another: everyone on it today is given the other from today, so
 *  everything the sheet shows is re-read. */
export function useMergeGrade(sheet: string) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: (v: { from: string; into: string }) => postJson<GradeMerge>(`${gradesPath(sheet)}/merge`, { user, ...v }),
    onSuccess: () => client.invalidateQueries({ predicate: (q) => sheetData(q.queryKey, sheet) }),
  });
}
