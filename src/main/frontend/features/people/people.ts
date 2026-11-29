import { useMemo } from 'react';
import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { liveKey, useLiveReads } from '../../api/liveReads';
import type { Held, Hold } from '../claims/claims';

/** The standard grades every sheet has; a sheet may add more of its own (see {@link useGrades}). */
export const GRADES: readonly Grade[] = ['A', 'B', 'C'];
/** A grade's code: one to three capital letters. */
export type Grade = string;

/** A grade of the sheet and whether it is retired. */
export type GradeRow = { grade: Grade; retired: boolean };

/** Under ['sheet', id], so loading the sheet re-reads it from the store. */
export const gradesKey = (sheet: string) => ['sheet', sheet, 'grades'] as const;

/** The sheet's grades, each with whether it is retired: the standard ones, then those the sheet added. Always read
 *  as the store holds them now (a live read), so a screen set to an as-of date still lists every grade of the sheet. */
export function useGradeRows(sheet: string) {
  return useQuery({
    queryKey: gradesKey(sheet),
    queryFn: () => getJson<GradeRow[]>(`/api/sheets/${encodeURIComponent(sheet)}/grades`, true),
  });
}

/** The sheet's grade codes, in order: the standard ones until the sheet's grades are read. */
export function useGrades(sheet: string): readonly Grade[] {
  const data = useGradeRows(sheet).data;
  return useMemo(() => (data ? data.map((g) => g.grade) : GRADES), [data]);
}

/** `version` rises with every saved change; a save carries the version its editor loaded. `retiredFrom` is the
 *  date the person is retired from (null: not retired); a person with one set counts as retired at once. `held`: the
 *  person has any hold; while one is in force they get no pool cut (their claims still count in every total). `patronIds`: the other
 *  people on the sheet this person has named as patrons, in the order named. */
export type Person = {
  id: number;
  name: string;
  /** The grade in force on the sheet's today. */
  grade: Grade;
  /** Every grade recorded for the person, each in force from its from-date (YYYY-MM-DD; null: from the beginning of
   *  time) until the next one. */
  grades: { from: string | null; grade: Grade }[];
  version: number;
  retiredFrom: string | null;
  /** The person's past retirements, oldest first: each from its from-date to the day they were unretired. A claim
   *  dated after the from and before the to of one is refused, as a claim after a retirement is. */
  retirements: { from: string; to: string }[];
  /** One per SNAPSHOT written for the person, oldest first: the day the sheet's today was leaving, and their
   *  due-total on it (a figure, or n/a). */
  snapshots: { day: string; dueTotal: string }[];
  held: boolean;
  /** The person's holds, in the order added: their OPEN claims dated within one count in no live total. */
  holds: Hold[];
  patronIds: number[];
  /** Whether the signed-in user watches the person. */
  watched: boolean;
  /** The person's own terms in days in force on the sheet's today; null: none (their grade's terms, or the sheet's, apply). */
  terms: number | null;
  /** Whether the person's retirement date is reached on the sheet's today: their OPEN and PENDING claims then count
   *  in no live total, as a hold's would. */
  retiredReached: boolean;
  /** The sheet the person was transferred from; null: they were not transferred here. */
  origin: string | null;
  /** The person's contact, trimmed and lower-cased; null: none. */
  contact: string | null;
  /** The person's tags: trimmed, lower-cased, repeats dropped, sorted. */
  tags: string[];
  /** The other names the person is found by, in the order added. */
  aliases: string[];
  /** Whether the person's name or an alias is used, as a name or alias, on another sheet of the sheet's tree (its
   *  ancestors and descendants): every edit of them is refused until it renames them out of the clash. */
  clashing: boolean;
  /** The reason of the person's flag while it is in force (the sheet's today on or before its until-date); null when
   *  none is. Only a steward may then open their claims. */
  flag: string | null;
  /** The user name who may approve or reject the person's PENDING claims as a steward may; null when none. */
  approver: string | null;
};

/** A person's name as the screen shows it: "<name> (<grade in force on the sheet's today>)". Exports, audit lines,
 *  the import and paste boxes and the selects of names use the plain name. */
export const shownName = (p: Pick<Person, 'name' | 'grade'>): string => `${p.name} (${p.grade})`;

/** Names (and aliases) compare without regard to case. */
export const compareNames = (a: string, b: string): number => {
  const x = a.toLowerCase();
  const y = b.toLowerCase();
  return x < y ? -1 : x > y ? 1 : a < b ? -1 : a > b ? 1 : 0;
};

/** The person's grade in force on a date (YYYY-MM-DD): the recorded grade with the latest from-date on or before it. */
export function gradeOn(person: Pick<Person, 'grade' | 'grades'>, date: string): Grade {
  let best: { from: string | null; grade: Grade } | undefined;
  for (const g of person.grades ?? []) {
    if (g.from !== null && g.from > date) continue;
    if (best === undefined || (best.from ?? '') < (g.from ?? '')) best = g;
  }
  return best?.grade ?? person.grade;
}

/** A person's grade by date, as a claim's due finds it. */
export const gradesOf = (person: Pick<Person, 'grade' | 'grades'> | undefined): GradeOn | undefined =>
  person === undefined ? undefined : (date) => gradeOn(person, date);

export type GradeOn = (date: string) => Grade;

/** A person's holds as the totals see them: a retirement reached sets aside every OPEN and PENDING claim, as a hold
 *  over all time would. */
const holdsOf = (p: Person): Hold[] =>
  p.retiredReached ? [...(p.holds ?? []), { from: null, to: null, retired: true }] : p.holds ?? [];

/** The holds of the people on the sheet (a retirement reached counting as one over all time), by person id. */
export const heldIds = (people: Person[] | undefined): Held => new Map((people ?? []).map((p) => [p.id, holdsOf(p)]));

/** The holds of one person (a retirement reached counting as one over all time), by their id. */
export const heldOf = (person: Person): Held => new Map([[person.id, holdsOf(person)]]);

/** The ids of the people whose retirement date is reached on the sheet's today: their OPEN and PENDING claims count
 *  in no total, claimed included. */
export function useRetiredReached(sheet: string): Set<number> {
  const people = usePeople(sheet).data;
  return useMemo(() => new Set((people ?? []).filter((p) => p.retiredReached).map((p) => p.id)), [people]);
}

export const isRetired = (p: Person) => p.retiredFrom !== null;

/** Under ['sheet', id], so loading the sheet re-reads it from the store. */
export const peopleKey = (sheet: string) => ['sheet', sheet, 'people'] as const;

/** The sheet's people, in list order: by their positions, a new person at the end. */
export function usePeople(sheet: string) {
  const live = useLiveReads();
  return useQuery({
    queryKey: liveKey(peopleKey(sheet), live),
    queryFn: () => getJson<Person[]>(`/api/sheets/${encodeURIComponent(sheet)}/people`, live),
  });
}

/** The person whose editor is open (`?person=<id>`), shared by the list and the form. */
export const EDITING_PARAM = 'person';

/** Pressing a person's Edit button announces it here, so the person form fills afresh with the person's values even
 *  when that person's editor is already open (say after a refused save). */
const EDIT_OPENED = 'officehq:person-edit-opened';
export const announceEditOpened = (personId: number): void => {
  window.dispatchEvent(new CustomEvent(EDIT_OPENED, { detail: personId }));
};
export const onEditOpened = (listener: (personId: number) => void): (() => void) => {
  const handler = (e: Event) => listener((e as CustomEvent<number>).detail);
  window.addEventListener(EDIT_OPENED, handler);
  return () => window.removeEventListener(EDIT_OPENED, handler);
};

/** Whether retired people are listed (`?retired=true`); off when the screen is first opened. */
export const SHOW_RETIRED_PARAM = 'retired';
