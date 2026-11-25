import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

export type Grade = 'A' | 'B' | 'C';
export const GRADES: Grade[] = ['A', 'B', 'C'];

/** One of a person's grades, in force from `from` (null: the beginning of time) until the next. */
export type DatedGrade = { from: string | null; grade: Grade };

/**
 * A person; `grade` is the one in force on the sheet's today when they were read, `grades` all of
 * them, earliest first (see {@link gradeOn}). `version` goes up with each save, and an editor sends back the one it loaded. A person
 * with a `retiredFrom` date is retired at once, whatever the date. While `held`, their OPEN claims
 * count in no live total.
 */
export type Person = { id: number; name: string; grade: Grade; grades: DatedGrade[]; version: number; retired: boolean; retiredFrom: string | null; held: boolean };

/** The person's grade in force on `date`: the one with the latest from-date on or before it, else the first. */
export function gradeOn(person: Person, date: string | undefined): Grade {
  if (date === undefined) return person.grade;
  let best: DatedGrade | undefined;
  for (const g of person.grades) {
    if (g.from !== null && g.from > date) continue;
    if (best === undefined || (best.from ?? '') <= (g.from ?? '')) best = g;
  }
  return best?.grade ?? person.grade;
}

export const peopleKey = (sheetId: string) => ['sheet', sheetId, 'people'] as const;

/** The people on the sheet, in the order they were added. */
export function usePeople(sheetId: string) {
  return useQuery({
    queryKey: peopleKey(sheetId),
    queryFn: () => getJson<Person[]>(`/api/sheets/${encodeURIComponent(sheetId)}/people`),
  });
}
