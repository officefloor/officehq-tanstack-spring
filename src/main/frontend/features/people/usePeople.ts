import { useLiveReads } from '../../api/liveReads';
import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** A grade's code: one to three capital letters. Every sheet has A, B and C; more can be added. */
export type Grade = string;
/** The grades every sheet starts with (see {@link useGrades} for a sheet's own). */
export const GRADES: Grade[] = ['A', 'B', 'C'];

/** One of the sheet's grades, and whether it is retired. */
export type GradeEntry = { grade: Grade; retired: boolean };

export const gradesKey = (sheetId: string) => ['sheet', sheetId, 'grades'] as const;

/**
 * The sheet's grades with whether each is retired: A, B and C, then those added, in the order added.
 * The grades are what the sheet has now, whatever the screen's as-of date: a grade added since is
 * still listed (with nothing on it then).
 */
export function useGradeEntries(sheetId: string) {
  return useQuery({
    queryKey: [...gradesKey(sheetId), 'live'],
    queryFn: () => getJson<GradeEntry[]>(`/api/sheets/${encodeURIComponent(sheetId)}/grades`, { live: true }),
  });
}

/** The sheet's grade codes, in order (A, B and C until they are read). */
export function useGrades(sheetId: string): Grade[] {
  const entries = useGradeEntries(sheetId);
  return entries.data ? entries.data.map((e) => e.grade) : GRADES;
}

/** One of a person's grades, in force from `from` (null: the beginning of time) until the next. */
export type DatedGrade = { from: string | null; grade: Grade };

/**
 * A person; `grade` is the one in force on the sheet's today when they were read, `grades` all of
 * them, earliest first (see {@link gradeOn}). `version` goes up with each save, and an editor sends back the one it loaded. A person
 * with a `retiredFrom` date is retired at once, whatever the date. `held` is whether they have any
 * hold; their OPEN claims dated within one of their `holds` (and not bound by a statement) count in
 * no live total.
 */
/** One of a person's own terms (null: none), in force from `from` (null: the beginning of time). */
export type DatedTerms = { from: string | null; terms: number | null };

export type Person = { id: number; name: string; grade: Grade; grades: DatedGrade[]; version: number; retired: boolean; retiredFrom: string | null; held: boolean; holds: Hold[]; terms: number | null; firstTerms?: number | null; termsHistory?: DatedTerms[]; contact: string | null; tags?: string[]; aliases: string[]; clashing?: boolean; originSheetId?: string | null; retirements?: Retirement[]; snapshots?: PersonSnapshot[]; flagReason?: string | null; flagUntil?: string | null; flagShown?: string; approver?: string };

/** One SNAPSHOT written for a person when the sheet's today changed: the day being left and their due-total then. */
export type PersonSnapshot = { day: string; dueTotal: string };

/** One of a person's holds: from `from` to `to` (null: open-ended), both days included. */
export type Hold = { from: string; to: string | null };
/** A past retirement: from its from-date to the day the person was unretired. */
export type Retirement = { from: string; to: string };

/** Whether the person's retirement date has been reached on `today` (on or after it). */
export function retiredOn(person: { retiredFrom: string | null }, today: string | undefined): boolean {
  return person.retiredFrom !== null && today !== undefined && today >= person.retiredFrom;
}

/** Whether `date` falls within any of the person's holds. */
export function heldOn(person: { holds: Hold[] }, date: string): boolean {
  return person.holds.some((h) => h.from <= date && (h.to === null || date <= h.to));
}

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

/** A person's name as the screen shows it: `<name> (<grade in force on date>)`. */
export function nameWithGrade(person: Person, date: string | undefined): string {
  return `${person.name} (${gradeOn(person, date)})`;
}

export const peopleKey = (sheetId: string) => ['sheet', sheetId, 'people'] as const;

/** The people on the sheet, in list order (each person's position in the list; new people at the end). */
export function usePeople(sheetId: string) {
  const { live, suffix } = useLiveReads();
  return useQuery({
    queryKey: [...peopleKey(sheetId), ...suffix],
    queryFn: () => getJson<Person[]>(`/api/sheets/${encodeURIComponent(sheetId)}/people`, { live }),
  });
}
