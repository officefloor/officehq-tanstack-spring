import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { sheetKey } from '../session/session';
import { GRADES } from '../people/people';
import type { Grade } from '../people/people';

/** A grade and whether it is retired on the sheet. */
export type GradeState = { grade: Grade; retired: boolean };

/** Query key for the sheet's grades; under sheetKey, so a re-load re-reads it. */
export const gradesKey = (sheet: string) => [...sheetKey(sheet), 'grades'] as const;

export const gradesPath = (sheet: string) => `/api/sheets/${encodeURIComponent(sheet)}/grades`;

/** Every grade, in order, with whether it is retired on the sheet. */
export function useGrades(sheet: string) {
  return useQuery({
    queryKey: gradesKey(sheet),
    queryFn: () => getJson<GradeState[]>(gradesPath(sheet)),
  });
}

/** The sheet's grades, in order (the built-in ones until the sheet's grades are read). */
export function useSheetGrades(sheet: string): Grade[] {
  const grades = useGrades(sheet);
  return grades.data ? grades.data.map((g) => g.grade) : [...GRADES];
}
