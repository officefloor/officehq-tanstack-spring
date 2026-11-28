import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

export const GRADES = ['A', 'B', 'C'] as const;
export type Grade = (typeof GRADES)[number];

/** `version` rises with every saved change; a save carries the version its editor loaded. */
export type Person = { id: number; name: string; grade: Grade; version: number };

/** Under ['sheet', id], so loading the sheet re-reads it from the store. */
export const peopleKey = (sheet: string) => ['sheet', sheet, 'people'] as const;

/** The sheet's people, in the order they were added. */
export function usePeople(sheet: string) {
  return useQuery({
    queryKey: peopleKey(sheet),
    queryFn: () => getJson<Person[]>(`/api/sheets/${encodeURIComponent(sheet)}/people`),
  });
}

/** The person whose editor is open (`?person=<id>`), shared by the list and the form. */
export const EDITING_PARAM = 'person';
