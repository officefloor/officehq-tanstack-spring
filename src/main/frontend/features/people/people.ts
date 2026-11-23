import { queryOptions, useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** `version` counts the person's saves; an edit sends the version it loaded. `retiredFrom` is the
 *  date the person is retired from (null while not retired); a date set means retired at once. */
export type Person = {
  id: number;
  name: string;
  grade: string;
  version: number;
  retired: boolean;
  retiredFrom: string | null;
  /** The person's past retirements, in the order they ended: from the date retired from to the
   *  day they were unretired. A claim dated after `from` and before `to` is refused. */
  pastRetirements: { from: string; to: string }[];
  /** Whether the person has any hold. */
  held: boolean;
  /** The person's holds, in the order made: `from` null is from the start, `to` null is no end
   *  (both inclusive). A hold in force on the sheet's today takes the person's cut in the pools
   *  (spread over the other members); it takes nothing out of any total. */
  holds: { from: string | null; to: string | null }[];
  /** Every grade the person has held, earliest first; `from` null is from the start. `grade` is
   *  the one in force on the sheet's today. */
  grades: { from: string | null; grade: string }[];
  /** The person's own terms in days in force on the sheet's today, or null when they have none
   *  then (their grade's, else the sheet's, terms apply). */
  terms: number | null;
  /** The person's own terms from the beginning of time, or null when none. */
  startTerms: number | null;
  /** The person's own terms recorded from later dates, earliest first (`terms` null: none). A
   *  claim's due-by uses those in force on its date: the latest from-date on or before it, else
   *  `startTerms`. */
  datedTerms: { from: string; terms: number | null }[];
  /** A steward's flag reason while it is in force on the sheet's today (null: none then). While
   *  it is, only a steward may open the person's claims. */
  flag?: string | null;
  /** The user who may approve or reject the person's PENDING claims as a steward may (null: none). */
  approver?: string | null;
  /** Whether the person's retirement date is reached on the sheet's today: their open claims not
   *  bound by a statement then count in no live total. */
  retiredNow: boolean;
  /** The person's contact (trimmed, lower-cased), or null when they have none. */
  contact: string | null;
  /** The person's tags (trimmed, lower-cased, without repeats), sorted. */
  tags: string[];
  /** The person's aliases, sorted as names are compared (ignoring case). */
  aliases: string[];
  /** Whether the person's name or an alias is already used on another sheet of the sheet's tree
   *  (its ancestors and the sheets below them): every edit of them is refused until it renames
   *  them clear of the tree. */
  clashing: boolean;
  /** The sheet the person was transferred from, or null when they were not transferred in. */
  origin: string | null;
  /** The person's snapshot lines, oldest first: one per SNAPSHOT written for them when the
   *  sheet's today changed, the day being left and their due-total on it (two decimals, or n/a). */
  snapshots: { day: string; dueTotal: string }[];
};

/** The person's grade in force on a day (yyyy-mm-dd): the one with the latest from-date on or before it. */
export function gradeOn(person: Person, day: string): string {
  let grade = person.grade;
  let best: string | null | undefined;
  for (const g of person.grades ?? []) {
    if ((g.from ?? '') > day) continue;
    if (best === undefined || (g.from ?? '') >= (best ?? '')) {
      best = g.from;
      grade = g.grade;
    }
  }
  return grade;
}

/** The search-param key of the "show retired" toggle: off unless set; loading a sheet leaves it. */
/** How the screen shows a person's name: `<name> (<grade in force on the sheet's today>)`.
 *  Exports, audit lines, import/paste boxes and selects keep the plain name. */
export function nameWithGrade(person: Pick<Person, 'name' | 'grade'>): string {
  return `${person.name} (${person.grade})`;
}

export const SHOW_RETIRED = 'showRetired';

export const GRADES = ['A', 'B', 'C'] as const;

/** The query key for the sheet's people; loading the sheet resets everything under ['sheet', id]. */
export const peopleKey = (sheetId: string) => ['sheet', sheetId, 'people'] as const;

/** The query for the sheet's people, in the order they were added. */
export const peopleQuery = (sheetId: string) =>
  queryOptions({
    queryKey: peopleKey(sheetId),
    queryFn: () => getJson<Person[]>(`/api/sheets/${encodeURIComponent(sheetId)}/people`),
  });

/** The sheet's people, in the order they were added. */
export function usePeople(sheetId: string) {
  return useQuery(peopleQuery(sheetId));
}

/** Whether a person's open claim dated on a day (yyyy-mm-dd), not bound by a statement, is left out
 *  of the live totals: their retirement date is reached. A hold leaves nothing out of the totals;
 *  it only takes the person's cut in the pools. */
// eslint-disable-next-line @typescript-eslint/no-unused-vars
export function leavesOut(person: Person, _day: string): boolean {
  return person.retiredNow === true;
}

/** Whether a day (yyyy-mm-dd) falls within any of the person's holds. */
export function heldOn(person: Person, day: string): boolean {
  return (person.holds ?? []).some((h) => (h.from === null || day >= h.from) && (h.to === null || day <= h.to));
}
