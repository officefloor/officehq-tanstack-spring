import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { sheetKey } from '../session/session';
import { asFlag, asString, useSearchParam } from '../../url/useSearchParam';

export const GRADES = ['A', 'B', 'C'] as const;
export type Grade = (typeof GRADES)[number];
/** `terms`: the person's own terms in days, null for none. `contact`: trimmed and lower-cased, null for none. `tags`: trimmed, lower-cased, without repeats, sorted. `aliases`: other names the person is found by, sorted as names are compared. `clashing`: the name or an alias is already a name or alias on another sheet of the sheet's tree (its ancestors and descendants); such a person cannot be edited until renamed out of the clash. `origin`: the sheet a transferred person came from, null for anyone else. `retiredFrom` set (whatever the date) means the person is retired; `held`: has any hold; `holds`: each from a date to an optional to-date (inclusive), leaving out of the live totals the OPEN and PENDING claims dated within it that no statement binds. */
export type Person = { id: number; name: string; grade: Grade; version: number; retiredFrom: string | null; held: boolean; holds: Hold[]; terms: number | null; contact: string | null; aliases: string[]; clashing: boolean; origin: string | null; pastRetirements: Retirement[]; tags: string[] };
/** A past retirement: from its from-date to the day the person was unretired. */
export type Retirement = { from: string; to: string };
export type Hold = { from: string; to: string | null };

/** Query key for the sheet's people; under sheetKey, so a re-load re-reads it. */
export const peopleKey = (sheet: string) => [...sheetKey(sheet), 'people'] as const;

export const peoplePath = (sheet: string) => `/api/sheets/${encodeURIComponent(sheet)}/people`;

/** The sheet's people, in list order (by their position). */
export function usePeople(sheet: string) {
  return useQuery({
    queryKey: peopleKey(sheet),
    queryFn: () => getJson<Person[]>(peoplePath(sheet)),
  });
}

/** The id of the person whose editor is open (`person` in the URL), '' when none. */
export const useEditingPerson = () => useSearchParam('person', asString);

/** Whether retired people are listed (`retired` in the URL): off until turned on, kept across sheet loads. */
export const useShowRetired = () => useSearchParam('retired', asFlag);
