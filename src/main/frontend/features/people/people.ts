import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { sheetKey } from '../session/session';
import { asFlag, asString, useSearchParam } from '../../url/useSearchParam';

export const GRADES = ['A', 'B', 'C'] as const;
export type Grade = (typeof GRADES)[number];
/** `retiredFrom` set (whatever the date) means the person is retired; `held`: on hold, their OPEN and PENDING claims count in no live total. */
export type Person = { id: number; name: string; grade: Grade; version: number; retiredFrom: string | null; held: boolean };

/** Query key for the sheet's people; under sheetKey, so a re-load re-reads it. */
export const peopleKey = (sheet: string) => [...sheetKey(sheet), 'people'] as const;

export const peoplePath = (sheet: string) => `/api/sheets/${encodeURIComponent(sheet)}/people`;

/** The sheet's people, in the order they were added. */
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
