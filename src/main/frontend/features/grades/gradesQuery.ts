import { useQuery } from '@tanstack/react-query';
import { getJson, postJson, putJson } from '../../api/http';
import { sheetKey } from '../sheet/sheetQuery';

/** A grade of the sheet (A, B, C) and whether it is retired: a retired grade cannot be chosen for a
 *  new person or in an edit; the people on it keep it. */
export type GradeView = { grade: string; retired: boolean };

export const gradesKey = (sheetId: string) => [...sheetKey(sheetId), 'grades'] as const;

const base = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}/grades`;

export function useGrades(sheetId: string, user: string) {
  return useQuery({
    queryKey: gradesKey(sheetId),
    queryFn: () => getJson<GradeView[]>(base(sheetId), user),
    enabled: sheetId !== '' && user !== '',
  });
}

/** Retire a grade; refused for one already retired (409). Resolves to the sheet's grades now. */
export function retireGrade(sheetId: string, grade: string, user: string) {
  return putJson<GradeView[]>(`${base(sheetId)}/${encodeURIComponent(grade)}/retired`, {}, user);
}


/** A steward merges a grade into another: everyone on it today is given the other from the sheet's
 *  today. Refused for the same grade twice (409) and for anyone but a steward (403). Resolves to how
 *  many people were given the other grade. */
export function mergeGrade(sheetId: string, from: string, into: string, user: string) {
  return postJson<{ merged: number }>(
    `/api/sheets/${encodeURIComponent(sheetId)}/people/merge-grade`,
    { from, into },
    user,
  );
}
