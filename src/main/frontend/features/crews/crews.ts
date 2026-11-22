import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { sheetKey } from '../session/session';
import { nameWithGrade } from '../people/people';
import type { Person } from '../people/people';

/** A person in a crew: their id and name (as the crew list had it). */
export type CrewPerson = { personId: number; name: string };
/**
 * A crew: its name, its lead and its members (in the order they were added). A crew whose lead left
 * the sheet has no lead: a null personId and a blank name.
 */
export type Crew = { name: string; lead: { personId: number | null; name: string }; members: CrewPerson[] };

/** Query key for the sheet's crews; under sheetKey, so a re-load re-reads it. */
export const crewsKey = (sheet: string) => [...sheetKey(sheet), 'crews'] as const;

export const crewsPath = (sheet: string) => `/api/sheets/${encodeURIComponent(sheet)}/crews`;

export const crewMembersPath = (sheet: string, crew: string) => `${crewsPath(sheet)}/${encodeURIComponent(crew)}/members`;

/** The sheet's crews, in the order they were added. */
export function useCrews(sheet: string) {
  return useQuery({
    queryKey: crewsKey(sheet),
    queryFn: () => getJson<Crew[]>(crewsPath(sheet)),
  });
}

/** A crew person's name as the people list now has it (so a rename shows at once), else as the crew had it. */
export function crewPersonName(c: { personId: number | null; name: string }, people: Person[] | undefined): string {
  return people?.find((p) => p.id === c.personId)?.name ?? c.name;
}

/**
 * A crew's due-total: the lead's and the members' due-totals (by person id, as two-decimal figures)
 * added up, n/a (or missing) skipped.
 */
export function crewDueTotal(crew: Crew, dues: Record<string, string>): string {
  let cents = 0;
  for (const p of [crew.lead, ...crew.members]) {
    const v = dues[String(p.personId)];
    if (v === undefined || v === 'n/a' || v === '' || Number.isNaN(Number(v))) continue;
    cents += Math.round(Number(v) * 100);
  }
  const sign = cents < 0 ? '-' : '';
  const a = Math.abs(cents);
  return `${sign}${Math.floor(a / 100)}.${String(a % 100).padStart(2, '0')}`;
}

/** A crew person's name with their grade in force today, when the people list has them; else as the crew had it. */
export function crewPersonLabel(c: { personId: number | null; name: string }, people: Person[] | undefined): string {
  const p = people?.find((x) => x.id === c.personId);
  return p ? nameWithGrade(p.name, p.grade) : c.name;
}

/** Which people a user sees on the people list: everyone unless restricted, else only these ids. */
export type Visible = { restricted: boolean; personIds: number[] };

/**
 * The people the user sees on the people list. Keyed under crewsKey (a crew change re-reads it) and
 * by when the people and roles were last read (a new person or a role change re-reads it).
 */
export function useVisiblePeople(sheet: string, user: string, peopleAt: number, rolesAt: number) {
  return useQuery({
    queryKey: [...crewsKey(sheet), 'visible-to', user, peopleAt, rolesAt] as const,
    queryFn: () => getJson<Visible>(`${crewsPath(sheet)}/visible-to/${encodeURIComponent(user)}`),
    placeholderData: keepPreviousData,
  });
}
