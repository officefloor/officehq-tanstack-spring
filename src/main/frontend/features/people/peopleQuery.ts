import { useQuery } from '@tanstack/react-query';
import { getJson, postJson, putJson } from '../../api/http';
import { sheetKey } from '../sheet/sheetQuery';

export const GRADES = ['A', 'B', 'C'] as const;

/** A person on a sheet as the store holds it; `version` goes up with every save. A person with a
 *  retirement date (`retiredFrom`, yyyy-MM-dd) counts as retired, whatever the date. */
export type Person = {
  id: number;
  name: string;
  /** The grade in force on the sheet's today. */
  grade: string;
  /** Every grade recorded, each from its date (null: from the beginning of time). */
  grades: { from: string | null; grade: string }[];
  version: number;
  retired: boolean;
  retiredFrom: string | null;
  /** Whether the person has any hold. */
  held: boolean;
  /** The person's holds, inclusive: from (null: the beginning of time) to (null: open-ended), yyyy-MM-dd. */
  holds: Hold[];
  /** The person's own terms in force on the sheet's today (days after a claim's date it is due by); null when they have none. */
  terms: number | null;
  /** The person's own terms from the beginning of time (before their earliest dated terms); null for none. */
  baseTerms?: number | null;
  /** The person's dated own terms, each from its date (yyyy-MM-dd) until the next; null terms: none of their own. */
  datedTerms?: { from: string; terms: number | null }[];
  /** The person's contact (trimmed, lower-cased); null when they have none. */
  contact: string | null;
  /** The other names the person goes by, sorted as names are compared. */
  aliases: string[];
  /** Whether the person's name or an alias is used on another sheet of the sheet's tree. */
  clashing: boolean;
  /** The sheet the person was transferred here from; null when they were not transferred here. */
  origin: string | null;
  /** The person's past retirements, from their from-date to the day they were unretired, yyyy-MM-dd. */
  pastRetirements: { from: string; to: string }[];
  /** The person's tags as stored: lower-cased, without repeats, sorted and comma separated ('' when they have none). */
  tags?: string;
  /** The reason of the person's flag while it is in force (the sheet's today on or before its until-date); '' otherwise. */
  flag?: string;
  /** The user who may approve or reject the person's PENDING claims as a steward may; '' for none. */
  approver?: string;
};
/** A hold on a person over dates, inclusive; a null end is open. */
export type Hold = { from: string | null; to: string | null };
/** The form's values; `gradeFrom` (yyyy-MM-dd, '' for the sheet's today) is the date the grade applies from;
 *  `termsFrom` (yyyy-MM-dd, '' for the beginning of time) the date the terms apply from. */
export type PersonInput = { name: string; grade: string; gradeFrom: string; terms: string; termsFrom: string; contact: string; tags: string };

/** A person's tags, sorted (empty for none). */
export function personTagList(person: Pick<Person, 'tags'>): string[] {
  return (person.tags ?? '').split(',').filter((t) => t !== '');
}

/** A person's tags as the screen shows them: sorted, comma and space separated ('' for none). */
export function personTagsShown(person: Pick<Person, 'tags'>): string {
  return personTagList(person).join(', ');
}

/** The form's tags as sent: '' (none) is null; the server trims, lower-cases, sorts and drops repeats. */
const tagsOf = (tags: string) => (tags.trim() === '' ? null : tags);

/** The form's terms as sent: '' (none) is null, else the whole number of days. */
const termsOf = (terms: string) => (terms.trim() === '' ? null : Number(terms.trim()));

/** The form's contact as sent: '' (none) is null; the server trims and lower-cases it. */
const contactOf = (contact: string) => (contact.trim() === '' ? null : contact);

/** A person's name as the screen shows it: `<name> (<grade in force on the sheet's today>)`.
 *  Exports, audit lines, import and paste boxes and selects keep the plain name. */
export const nameShown = (person: Pick<Person, 'name' | 'grade'>) => `${person.name} (${person.grade})`;

/** The person's grade in force on a date (yyyy-MM-dd): of the grades started by then, the latest. */
export function gradeOn(person: Pick<Person, 'grade' | 'grades'>, date: string): string {
  let best: { from: string | null; grade: string } | undefined;
  for (const g of person.grades ?? []) {
    if (g.from !== null && g.from > date) continue;
    if (best === undefined || (best.from ?? '') < (g.from ?? '')) best = g;
  }
  return best?.grade ?? person.grade;
}

// Kept under the sheet's key, so (re-)loading a sheet drops it and re-reads it from the store.
export const peopleKey = (sheetId: string) => [...sheetKey(sheetId), 'people'] as const;

const base = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}/people`;

/** The sheet's people, in list order (each person's place in the list). */
export function usePeople(sheetId: string, user: string, enabled: boolean) {
  return useQuery({
    queryKey: peopleKey(sheetId),
    queryFn: () => getJson<Person[]>(base(sheetId), user),
    enabled: enabled && sheetId !== '' && user !== '',
  });
}

export function addPerson(sheetId: string, input: PersonInput, user: string) {
  return postJson<Person>(base(sheetId), { name: input.name, grade: input.grade, terms: termsOf(input.terms), termsFrom: input.termsFrom === '' ? null : input.termsFrom, contact: contactOf(input.contact), tags: tagsOf(input.tags) }, user);
}

/** Save an edit made to `version` of the person; refused (412) when someone saved it since. */
export function updatePerson(sheetId: string, id: number, version: number, input: PersonInput, user: string) {
  return putJson<Person>(
    `${base(sheetId)}/${id}`,
    { name: input.name, grade: input.grade, gradeFrom: input.gradeFrom === '' ? null : input.gradeFrom, version, terms: termsOf(input.terms), termsFrom: input.termsFrom === '' ? null : input.termsFrom, contact: contactOf(input.contact), tags: tagsOf(input.tags) },
    user,
  );
}

/** Give the person a grade from the sheet's today from their row, as the person form would; refused
 *  (412) when someone saved the person since `version`. */
export function gradePerson(sheetId: string, id: number, version: number, grade: string, user: string) {
  return postJson<Person>(`${base(sheetId)}/${id}/grade`, { grade, version }, user);
}

/** Put a hold on the person from a date ('' for the sheet's today) to a date ('' for open-ended);
 *  refused (400) when it ends before it starts. */
export function holdPerson(sheetId: string, id: number, from: string, to: string, user: string) {
  return postJson<Person>(`${base(sheetId)}/${id}/hold`, { from: from === '' ? null : from, to: to === '' ? null : to }, user);
}

/** A steward flags the person with a reason until a date ('' for the sheet's today); refused for
 *  anyone else or a blank reason. */
export function flagPerson(sheetId: string, id: number, reason: string, until: string, user: string) {
  return postJson<Person>(`${base(sheetId)}/${id}/flag`, { reason, until: until === '' ? null : until }, user);
}

/** Give the person an alias; refused when blank or already a name or alias on the sheet. */
export function addAlias(sheetId: string, id: number, alias: string, user: string) {
  return postJson<Person>(`${base(sheetId)}/${id}/aliases`, { alias }, user);
}

/** Set the person's approver: a user name ('' for none). */
export function setApprover(sheetId: string, id: number, user: string, by: string) {
  return postJson<Person>(`${base(sheetId)}/${id}/approver`, { user }, by);
}

/** Retire the person from a date ('' for the sheet's today). */
export function retirePerson(sheetId: string, id: number, from: string, user: string) {
  return postJson<Person>(`${base(sheetId)}/${id}/retire`, { from: from === '' ? null : from }, user);
}

/** Unretire a retired person on the sheet's today. */
export function unretirePerson(sheetId: string, id: number, user: string) {
  return postJson<Person>(`${base(sheetId)}/${id}/unretire`, {}, user);
}

/** Give the selected people a grade from a date ('' for the sheet's today), in list order; how many changed. */
export function bulkGrade(sheetId: string, ids: number[], grade: string, from: string, user: string) {
  return postJson<{ graded: number }>(`${base(sheetId)}/bulk-grade`, { ids, grade, from: from === '' ? null : from }, user);
}

/** Retire the selected people from a date ('' for the sheet's today), in list order; how many were retired. */
export function bulkRetire(sheetId: string, ids: number[], from: string, user: string) {
  return postJson<{ retired: number }>(`${base(sheetId)}/bulk-retire`, { ids, from: from === '' ? null : from }, user);
}

/** Hold the selected people from a date ('' for the sheet's today) to a date ('' open-ended), in list order; how many were held. */
export function bulkHold(sheetId: string, ids: number[], from: string, to: string, user: string) {
  return postJson<{ held: number }>(`${base(sheetId)}/bulk-hold`, { ids, from: from === '' ? null : from, to: to === '' ? null : to }, user);
}

/** A steward merges the person into another; refused for anyone else, the same person, or either retired. */
export function mergePerson(sheetId: string, id: number, intoId: number, user: string) {
  return postJson<Person>(`${base(sheetId)}/${id}/merge`, { intoId }, user);
}

/** The steward who made the last merge into the person undoes it, on the sheet-today it was made;
 *  refused for anyone else, a person with no merge to undo, or any later day. */
export function undoMerge(sheetId: string, id: number, user: string) {
  return postJson<void>(`${base(sheetId)}/${id}/merge-undo`, {}, user);
}

/** A steward transfers the person to another sheet by its id; refused for anyone else, a retired
 *  person, this sheet's own id, or a name, alias or contact already on the other sheet. */
export function transferPerson(sheetId: string, id: number, toSheet: string, user: string) {
  return postJson<void>(`${base(sheetId)}/${id}/transfer`, { toSheet }, user);
}

/** A steward undoes the transfer that brought the person here, on the sheet-today they arrived;
 *  refused for anyone else, a person who did not arrive by transfer, or any later day. */
export function undoTransfer(sheetId: string, id: number, user: string) {
  return postJson<void>(`${base(sheetId)}/${id}/transfer-undo`, {}, user);
}

/** Import lines of name,grade,terms,contact: a line naming a person on the sheet (by name or alias)
 *  updates them, any other adds a person; all or none. How many were added and updated. */
export function importPeople(sheetId: string, text: string, user: string) {
  return postJson<{ added: number; updated: number }>(`${base(sheetId)}/import`, { text }, user);
}

/** Move the person one place up or down the list, swapping with the person there; refused (422)
 *  for the top person moving up or the bottom one moving down. */
export function movePerson(sheetId: string, id: number, direction: 'up' | 'down', user: string) {
  return postJson<void>(`${base(sheetId)}/${id}/move-${direction}`, {}, user);
}
