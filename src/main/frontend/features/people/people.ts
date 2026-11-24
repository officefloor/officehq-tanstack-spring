import { useQuery } from '@tanstack/react-query';
import { asUser, getJson, postJson, putJson } from '../../api/http';
import { useCurrentUser } from '../session/session';
import { sheetKey } from '../sheet/sheet';

export const GRADES = ['A', 'B', 'C'] as const;

/** A person on a sheet, as the store holds them. */
export type Person = {
  id: number; name: string; grade: string; version: number;
  /** How many statements were taken for them, and the last one's due-total (null: none or n/a) and date. */
  statementCount: number; statedTotal: string | null; statementDate: string | null;
  /** Retired once a retirement date is set, whatever the date; claims dated after it are refused. */
  retired: boolean; retiredFrom: string | null;
  /** On hold: their OPEN claims count in no live total (their SETTLED claims still do). */
  held: boolean;
  /** The ids of the people they have named as patrons, in the order named. */
  patronIds: number[];
};
/** `version` is the version of the person the editor loaded; a save from an older one is refused. */
export type PersonInput = { name: string; grade: string; version?: number };

/** Under the sheet's key, so loading the sheet re-reads its people. */
export const peopleKey = (sheetId: string) => [...sheetKey(sheetId), 'people'] as const;

const base = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}/people`;

export function addPerson(sheetId: string, p: PersonInput, user: string): Promise<Person> {
  return postJson<Person>(base(sheetId), p, asUser(user));
}

export function updatePerson(sheetId: string, id: number, p: PersonInput, user: string): Promise<Person> {
  return putJson<Person>(`${base(sheetId)}/${id}`, p, asUser(user));
}

/** Takes a statement for the person: records their due-total and binds their counting claims. */
export function takeStatement(sheetId: string, id: number, user: string): Promise<unknown> {
  return postJson<unknown>(`${base(sheetId)}/${id}/statement`, {}, asUser(user));
}

/** Retires the person from a date (blank takes the sheet's today). */
export function retirePerson(sheetId: string, id: number, date: string, user: string): Promise<Person> {
  return postJson<Person>(`${base(sheetId)}/${id}/retire`, { date: date === '' ? null : date }, asUser(user));
}

/** Puts the person on hold, or takes them off it again. */
export function toggleHold(sheetId: string, id: number, user: string): Promise<Person> {
  return postJson<Person>(`${base(sheetId)}/${id}/hold`, {}, asUser(user));
}

/** Names another person on the sheet as the person's patron (not themselves, not one already named). */
export function addPatron(sheetId: string, id: number, patronId: number, user: string): Promise<Person> {
  return postJson<Person>(`${base(sheetId)}/${id}/patrons`, { patronId }, asUser(user));
}

/** The claims that count in live totals for their people: a held person's OPEN claims are left out. */
export function liveClaims<C extends { personId: number; status: string }>(claims: C[], people: Person[]): C[] {
  const held = new Set(people.filter((p) => p.held).map((p) => p.id));
  return claims.filter((c) => !(c.status === 'OPEN' && held.has(c.personId)));
}

/** The sheet's people, in the order they were added. */
export function usePeople(sheetId: string) {
  const [user] = useCurrentUser();
  return useQuery({
    queryKey: peopleKey(sheetId),
    queryFn: () => getJson<Person[]>(base(sheetId), asUser(user)),
    enabled: sheetId !== '' && user !== '',
  });
}
