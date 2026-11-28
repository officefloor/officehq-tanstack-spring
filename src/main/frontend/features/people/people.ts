import { useSyncExternalStore } from 'react';
import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { useCurrentSheet } from '../session/session';

/**
 * A person; `version` is raised on every save (an edit sends the version its editor loaded). A
 * person with a retirement date (`retiredFrom`) is retired, whatever the date. `holds` are the
 * person's holds (`held`: they have any); a hold takes none of their claims out of any total — it only
 * takes their cut out of the pools (their share is spread over the others). `patronIds` are the other people on the
 * sheet the person has named as patrons, in the order named. `grades` are every grade the person has been given, each
 * from its from-date (null: from the beginning of time); `grade` is the one in force on the sheet's
 * today.
 */
export type Person = {
  id: number;
  name: string;
  grade: string;
  version: number;
  retired: boolean;
  retiredFrom: string | null;
  /** Whether the retirement date is reached on the sheet's today: their open, unbound claims count in no live total. */
  retiredNow: boolean;
  held: boolean;
  holds: PersonHold[];
  patronIds: number[];
  grades: PersonGrade[];
  /** The person's own terms (days) in force on the sheet's today; null: none (their grade's, else the sheet's, apply). */
  terms: number | null;
  /** The person's own terms from the beginning of time; null: none. */
  baseTerms: number | null;
  /** The person's own terms recorded from a from-date (terms null: none), earliest first. */
  datedTerms: { terms: number | null; from: string }[];
  /** The person's contact (trimmed, lower-cased); null: none. */
  contact: string | null;
  /** The person's tags: lower-case, sorted, comma separated; null: none. */
  tags: string | null;
  /** The person's aliases (other names they go by), sorted as names are compared. */
  aliases: string[];
  /** Whether the person's name or an alias is used on another sheet of the sheet's tree. */
  clashing: boolean;
  /** The sheet the person was transferred from; null for anyone added on this sheet. */
  origin: string | null;
  /** The person's past retirements, each from its from-date to the day they were unretired. */
  pastRetirements: PersonRetirement[];
  /** The person's snapshot lines, oldest first: "<the day left> <due-total>", one per SNAPSHOT written for them. */
  snapshots: string[];
  /** The reason of the person's flag while it is in force on the sheet's today; empty otherwise. */
  flagShown: string;
  /** The reason of the person's latest flag (null: never flagged) and the last day it is in force. */
  flagReason: string | null;
  flagUntil: string | null;
  /** The user who may approve or reject the person's PENDING claims as a steward may; empty: none. */
  approver: string;
};

/** One past retirement: from its from-date to the day the person was unretired. */
export type PersonRetirement = { from: string; to: string };

/** One hold on a person: from its from-date to its to-date, both inclusive (null: open-ended). */
export type PersonHold = { from: string | null; to: string | null };

/** One grade a person has been given, applying from its from-date (null: from the beginning of time). */
export type PersonGrade = { grade: string; from: string | null };

/** The person's grade in force on a date (yyyy-mm-dd): the one with the latest from-date on or before it. */
export function gradeOn(person: Pick<Person, 'grade' | 'grades'>, date: string): string | undefined {
  if (!person.grades || date === '') return person.grade;
  let best: PersonGrade | undefined;
  for (const g of person.grades) {
    if (g.from !== null && g.from > date) continue;
    if (best === undefined || (best.from ?? '') <= (g.from ?? '')) best = g;
  }
  return best?.grade;
}

/** A person's name as the screen shows it: "<name> (<grade in force on the date>)". Exports, audit
 *  lines, the import and paste boxes and the selects of names use the plain name instead. */
export function shownName(person: Pick<Person, 'name' | 'grade' | 'grades'>, date: string): string {
  const grade = gradeOn(person, date);
  return grade ? `${person.name} (${grade})` : person.name;
}

/** The grades every sheet has; a sheet's own list (useGrades) adds those added to it. */
export const GRADES = ['A', 'B', 'C'] as const;

export const gradesKey = (sheet: string) => ['sheet', sheet, 'grades'] as const;

/** A grade as the server lists it: its code and whether it is retired on the sheet. */
export type GradeRow = { grade: string; retired: boolean };

/** The active sheet's grades, as rows: A, B and C, then those added to it, in the order added. */
export function useGradeRows() {
  const [sheet] = useCurrentSheet();
  return useQuery({
    queryKey: gradesKey(sheet),
    queryFn: () => getJson<GradeRow[]>(`/api/sheets/${encodeURIComponent(sheet)}/grades`),
    enabled: sheet !== '',
  });
}

/** The active sheet's grade codes (A, B and C until the sheet's list is read). */
export function useGrades(): readonly string[] {
  const rows = useGradeRows();
  return rows.data ? rows.data.map((g) => g.grade) : GRADES;
}

export const peopleKey = (sheet: string) => ['sheet', sheet, 'people'] as const;

/** The active sheet's people, in list order (by position; new people go to the end). Kept under ['sheet', id]. */
export function usePeople() {
  const [sheet] = useCurrentSheet();
  return useQuery({
    queryKey: peopleKey(sheet),
    queryFn: () => getJson<Person[]>(`/api/sheets/${encodeURIComponent(sheet)}/people`),
    enabled: sheet !== '',
  });
}

// "Show retired": this screen's own choice (not the sheet's). Off when the screen is first opened,
// and left as it is by loading a sheet.
let showRetired = false;
const listeners = new Set<() => void>();

export function useShowRetired(): [boolean, (on: boolean) => void] {
  const on = useSyncExternalStore(
    (l) => {
      listeners.add(l);
      return () => listeners.delete(l);
    },
    () => showRetired,
  );
  const set = (next: boolean) => {
    showRetired = next;
    listeners.forEach((l) => l());
  };
  return [on, set];
}

/** How the people list is ordered on this user's screen: only what is shown, never the positions. */
export const SORT_KEYS = ['added', 'name', 'grade', 'due-total'] as const;
export type SortKey = (typeof SORT_KEYS)[number];

let sortBy: SortKey = 'added';
const sortListeners = new Set<() => void>();

export function useSortBy(): [SortKey, (key: SortKey) => void] {
  const key = useSyncExternalStore(
    (l) => {
      sortListeners.add(l);
      return () => sortListeners.delete(l);
    },
    () => sortBy,
  );
  const set = (next: SortKey) => {
    sortBy = next;
    sortListeners.forEach((l) => l());
  };
  return [key, set];
}

/** A name as names are compared: without regard to case. */
export const nameKey = (name: string) => name.toLowerCase();
