import { useMemo } from 'react';
import { useQuery } from '@tanstack/react-query';
import { asUser, getJson, postJson } from '../../api/http';
import { useCurrentUser } from '../session/session';
import { sheetKey } from '../sheet/sheet';

/** One of the grades and whether it is retired on the sheet: a retired grade cannot be chosen for
 *  a person any more (people already on it keep it). */
export type GradeState = { grade: string; retired: boolean };

/** Under the sheet's key, so loading the sheet re-reads its grades. */
export const gradesKey = (sheetId: string) => [...sheetKey(sheetId), 'grades'] as const;

const base = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}/grades`;

/** Retires a grade; the server refuses a grade already retired. */
export function retireGrade(sheetId: string, grade: string, user: string): Promise<GradeState> {
  return postJson<GradeState>(`${base(sheetId)}/retire`, { grade }, asUser(user));
}

/** Adds a grade (one to three capital letters, blanks around it ignored); the server refuses
 *  anything else, and a code that is already a grade. */
export function addGrade(sheetId: string, grade: string, user: string): Promise<GradeState> {
  return postJson<GradeState>(base(sheetId), { grade }, asUser(user));
}

/** The grades every sheet starts with. */
export const BASE_GRADES: readonly string[] = ['A', 'B', 'C'];

/** The sheet's grade codes, in order: A, B and C, then those added, in the order added. Every
 *  grade select, the summary, the rates and the rate calendar list these. */
export function useSheetGrades(sheetId: string): readonly string[] {
  const data = useGrades(sheetId).data;
  return useMemo(() => (data === undefined ? BASE_GRADES : data.map((g) => g.grade)), [data]);
}

/** The grades, in order, each with whether it is retired. */
export function useGrades(sheetId: string) {
  const [user] = useCurrentUser();
  return useQuery({
    queryKey: gradesKey(sheetId),
    queryFn: () => getJson<GradeState[]>(base(sheetId), asUser(user)),
    enabled: sheetId !== '' && user !== '',
  });
}

/** A grade merged into another, and how many people were moved to it. */
export type GradeMergeResult = { from: string; into: string; moved: number };

/** Merges a grade into another; the server refuses anyone but a steward, and the same grade twice. */
export function mergeGrade(sheetId: string, from: string, into: string, user: string): Promise<GradeMergeResult> {
  return postJson<GradeMergeResult>(`${base(sheetId)}/merge`, { from, into }, asUser(user));
}
