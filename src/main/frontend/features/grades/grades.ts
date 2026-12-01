import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useSubmitMutation } from '../../api/useSubmitMutation';
import { getJson, postJson } from '../../api/http';
import { sheetData, useCurrentUser } from '../session/session';

/** The grades every sheet has; a sheet's own grades are listed after them. */
export const BASE_GRADES = ['A', 'B', 'C'] as const;

/** A grade on the sheet and whether it is retired (people on it keep it; no one can be given it). */
export type Grade = { grade: string; retired: boolean };

const gradesPath = (sheet: string) => `/api/sheets/${encodeURIComponent(sheet)}/grades`;

/** The sheet's grades, A to C then those added to it, each with whether it is retired. */
export function useGrades(sheet: string) {
  return useQuery({
    queryKey: ['grades', sheet],
    queryFn: () => getJson<Grade[]>(gradesPath(sheet)),
  });
}

/** The codes of the sheet's grades, in order: what every grade select, the summary and the rates list.
 *  A, B and C until the sheet's grades have arrived. */
export function useGradeCodes(sheet: string): string[] {
  const grades = useGrades(sheet);
  return grades.data ? grades.data.map((g) => g.grade) : [...BASE_GRADES];
}

/** Add a grade to the sheet: a code of one to three capital letters not yet a grade; anything else is
 *  refused. Every screen that lists the grades re-reads them. */
export function useAddGrade(sheet: string) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: (grade: string) => postJson<Grade>(gradesPath(sheet), { user, grade }),
    onSuccess: () => client.invalidateQueries({ queryKey: ['grades', sheet] }),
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
