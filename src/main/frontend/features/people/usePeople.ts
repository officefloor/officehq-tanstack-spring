import { queryOptions, useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** A grade code: A, B, C, or one added to the sheet (one to three capital letters). */
export type Grade = string;
/** The grades every sheet has; a sheet's own list (with those added) is `useGradeCodes`. */
export const GRADES: Grade[] = ['A', 'B', 'C'];
// `version` is raised each time the person is saved; an editor sends back the one it loaded.
// `retired` is true as soon as a retirement date (`retiredFrom`) is set, whatever the date.
// `grade` is the grade in force on the sheet's today; `grades` is every grade recorded, each in
// force from its `from` (null: the beginning of time) until the next.
/** A hold on a person: from `from` to `to` (both inclusive; `to` null: open-ended). */
export type HoldView = { from: string; to: string | null };

/** Each person's holds, by person id, for deciding which claims count. */
export type Holds = ReadonlyMap<number, HoldView[]>;

export type PersonView = {
  id: number;
  name: string;
  grade: Grade;
  grades: { from: string | null; grade: Grade }[];
  version: number;
  retired: boolean;
  retiredFrom: string | null;
  /** Whether the retirement date is reached on the sheet's today: from then their open (OPEN or PENDING)
   *  claims count in no live total unless a statement binds them, as a hold's would. */
  retiredNow: boolean;
  /** Whether the person has any hold (see `holds`). */
  held: boolean;
  /** The person's holds, earliest first: their open (OPEN or PENDING) claims dated within one count in no
   *  live total unless a statement binds them (their SETTLED ones always count). */
  holds: HoldView[];
  /** The ids of the people this person has named as patrons, in the order they were named. */
  patronIds: number[];
  /** The person's own terms in days in force on the sheet's today, or null when they have none (their
   *  grade's, else the sheet's, apply). */
  terms: number | null;
  /** The person's own terms recorded from the beginning of time, or null for none. */
  ownTerms: number | null;
  /** The terms recorded since, earliest first, each in force from its from-date (null terms: none). */
  termsHistory: { from: string; terms: number | null }[];
  /** The reason of the person's flag while the sheet's today is on or before its until date, else "". */
  flag: string;
  /** The user who may approve or reject the person's PENDING claims as a steward may, else "". */
  approver: string;
  /** The person's contact, trimmed and lower-cased, or null when they have none. */
  contact: string | null;
  /** The person's tags: sorted, comma and space separated; blank when none. */
  tags: string;
  /** The sheet a transferred person came from, or null when they were never transferred. */
  origin: string | null;
  /** The person's aliases, sorted as names are compared (ignoring case). */
  aliases: string[];
  /** The person's past retirements (ended by unretiring them), earliest first: from `from` to the day
   *  they were unretired (`to`). A claim dated after the from and before the to of one is refused. */
  pastRetirements: { from: string; to: string }[];
  /** Whether the person's name or an alias is also a name or alias on another sheet of the sheet's tree. */
  clashing: boolean;
};

/**
 * The person whose name, else whose alias, is the given one, compared as names are (ignoring case and
 * surrounding spaces); undefined when there is none.
 */
export function findByNameOrAlias(people: PersonView[] | undefined, name: string): PersonView | undefined {
  const key = name.trim().toLowerCase();
  if (!key) return undefined;
  const list = people ?? [];
  return (
    list.find((p) => p.name.trim().toLowerCase() === key) ??
    list.find((p) => p.aliases.some((a) => a.trim().toLowerCase() === key))
  );
}

/** The person's grade in force on the date (an ISO date): the latest recorded on or before it. */
/** How the screen shows a person's name: `<name> (<grade in force on the sheet's today>)`. */
export function nameWithGrade(person: Pick<PersonView, 'name' | 'grade'>): string {
  return `${person.name} (${person.grade})`;
}

export function gradeOn(person: PersonView, date: string): Grade {
  let best: { from: string | null; grade: Grade } | undefined;
  for (const g of person.grades) {
    if (g.from !== null && g.from > date) continue;
    if (!best || (g.from !== null && (best.from === null || g.from > best.from))) best = g;
  }
  return best?.grade ?? person.grade;
}

/** The retirement a claim dated `date` (an ISO date) falls after, as text (`from`, or `from to to` for a
 *  past one), or null when it falls after none: after the current retirement date, or after the from and
 *  before the to of a past retirement. */
export function retiredAround(person: PersonView, date: string): string | null {
  if (person.retiredFrom !== null && date > person.retiredFrom) return person.retiredFrom;
  const past = (person.pastRetirements ?? []).find((r) => date > r.from && date < r.to);
  return past ? `${past.from} to ${past.to}` : null;
}

/** A hold covering every date: a person whose retirement date is reached is left out like one. */
const RETIRED_HOLD: HoldView = { from: '0000-01-01', to: null };

/** The holds of these people, by person id, for deciding which claims count — a person whose retirement
 *  date is reached counts as held on every date. */
export function holdsOf(people: PersonView[] | undefined): Holds {
  return new Map((people ?? []).map((p) => [p.id, p.retiredNow ? [...(p.holds ?? []), RETIRED_HOLD] : p.holds ?? []]));
}

/** Whether these holds (from `holdsOf`) mark a person whose retirement date is reached. */
export function retiredIn(holds: HoldView[] | undefined): boolean {
  return (holds ?? []).includes(RETIRED_HOLD);
}

/** Whether one of the holds covers the date (an ISO date). */
export function heldOn(holds: HoldView[] | undefined, date: string): boolean {
  return (holds ?? []).some((h) => h.from <= date && (h.to === null || date <= h.to));
}

export const peopleKey = (sheetId: string) => ['sheet', sheetId, 'people'] as const;

// The sheet's people, in list order (their positions), as the store holds them. Keyed under the
// sheet, so re-loading the sheet re-reads them.
export const peopleQuery = (sheetId: string) =>
  queryOptions({
    queryKey: peopleKey(sheetId),
    queryFn: () => getJson<PersonView[]>(`/api/sheets/${encodeURIComponent(sheetId)}/people`),
  });

export function usePeople(sheetId: string) {
  return useQuery(peopleQuery(sheetId));
}
