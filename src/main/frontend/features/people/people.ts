import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useSubmitMutation } from '../../api/useSubmitMutation';
import { getJson, postJson, putJson } from '../../api/http';
import { asFlag, asString, useSearchParam } from '../../url/useSearchParam';
import { sheetData, useCurrentUser } from '../session/session';

/** The grades every sheet has; the sheet's own grades come from `useGradeCodes` (grades feature). */
export { BASE_GRADES as GRADES } from '../grades/grades';

/** A person; `version` is raised on every save, and an editor's save names the version it loaded.
 *  `retiredFrom` (YYYY-MM-DD) is null when not retired; a person with it set counts as retired. */
export type Person = { id: number; name: string;
  /** The grade in force on the sheet's today. */
  grade: string;
  /** The person's own terms in days in force on the sheet's today; null when they have none then. */
  terms: number | null;
  /** The person's contact (trimmed, lower-cased); null when they have none. */
  contact: string | null;
  /** The person's tags, sorted (trimmed, lower-cased, repeats dropped); empty when none. */
  tags: string[];
  /** Every grade the person holds, by from-date (null: from the beginning of time). */
  grades: GradeSpan[];
  version: number; retired: boolean; retiredFrom: string | null;
  /** The person's past retirements, by from-date: each from its from-date to the day they were unretired. */
  retirements: RetirementSpan[];
  /** The person's snapshot lines, oldest first: one per change of the sheet's today, as
   *  "<the day being left> <due-total>". */
  snapshots: string[];
  /** Whether the person has any hold at all. */
  held: boolean;
  /** The person's holds, by from-date: while one is in force on the sheet's today the person
   *  gets no cut of a pool; their claims still count in every total. */
  holds: HoldSpan[];
  /** The ids of the people this person has named as patrons. */
  patrons: number[];
  /** The users watching this person, in the order they started watching. */
  watchers: string[];
  /** Other names the person is known by, sorted as names are compared. */
  aliases: string[];
  /** Whether the person's name or an alias is used as a name or alias on another sheet of the
   *  sheet's tree (its ancestors, its descendants and theirs). */
  clashing: boolean;
  /** The sheet the person was transferred from; null when they were not transferred in. */
  origin: string | null;
  /** The reason of the steward's flag in force on the sheet's today; null when none is. */
  flag: string | null;
  /** The user named as the person's approver; null when none is. */
  approver: string | null };
export type PersonFields = { name: string; grade: string;
  /** The date an editor's grade is recorded from (YYYY-MM-DD); blank takes the sheet's today. */
  gradeFrom?: string;
  /** The person's own terms in days; blank for none. Left out of an editor's save, the person's terms are kept. */
  terms?: string;
  /** The date the terms are recorded from (YYYY-MM-DD); blank records them from the beginning of time. */
  termsFrom?: string;
  /** The person's contact; blank for none. */
  contact?: string;
  /** The person's tags, comma separated; blank for none. */
  tags?: string };

/** A hold from a date (YYYY-MM-DD; null from the beginning of time) to a to-date (null: open-ended), both inclusive. */
/** A past retirement: from its from-date to the day the person was unretired (YYYY-MM-DD). */
export type RetirementSpan = { from: string; to: string };

export type HoldSpan = { from: string | null; to: string | null };

/** Whether one of the holds covers the date (YYYY-MM-DD). */
export function heldOn(holds: HoldSpan[] | undefined, date: string): boolean {
  return (holds ?? []).some((h) => (h.from === null || h.from <= date) && (h.to === null || date <= h.to));
}

/** A name as the screen shows it beside its grade in force today: `<name> (<grade>)`, or the
 *  plain name when there is no grade. Exports, audit lines, import/paste boxes and selects of
 *  names keep the plain name. */
export function nameWithGrade(name: string, grade: string | null | undefined): string {
  return grade ? `${name} (${grade})` : name;
}

/** A grade a person holds from a date (YYYY-MM-DD; null from the beginning of time). */
export type GradeSpan = { from: string | null; grade: string };

/** The grade in force on a date (YYYY-MM-DD): the one with the latest from-date on or before it. */
export function gradeOn(grades: GradeSpan[] | undefined, date: string): string | undefined {
  let best: GradeSpan | undefined;
  for (const g of grades ?? []) {
    if (g.from !== null && g.from > date) continue;
    if (best === undefined || (best.from ?? '') < (g.from ?? '')) best = g;
  }
  return best?.grade;
}

const peoplePath = (sheet: string) => `/api/sheets/${encodeURIComponent(sheet)}/people`;

/** Which person's editor is open (their id), or '' when the form adds a new person. */
export const useEditingPerson = () => useSearchParam('editPerson', asString);

/** Whether retired people are listed: off when the screen is first opened; loading a sheet leaves it as it is. */
export const useShowRetired = () => useSearchParam('showRetired', asFlag);

/** The sheet's people, in list order (each one's position, which the up and down buttons swap). */
export function usePeople(sheet: string) {
  return useQuery({
    queryKey: ['people', sheet],
    queryFn: () => getJson<Person[]>(peoplePath(sheet)),
  });
}

/** Add a person (no id) or save an existing one's editor, from the version of the person it loaded.
 *  The server refuses an editor's save with 412 when someone else has saved the person since. */
export function useSavePerson(sheet: string) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: ({ id, version, ...f }: PersonFields & { id?: number; version?: number }) =>
      id === undefined
        ? postJson<Person>(peoplePath(sheet), { user, ...f })
        : putJson<Person>(`${peoplePath(sheet)}/${id}`, { user, version, ...f }),
    onSuccess: () => {
      // a person's tags join the sheet's tags ever used
      void client.invalidateQueries({ queryKey: ['claims', sheet, 'tags'] });
      return client.invalidateQueries({ queryKey: ['people', sheet] });
    },
  });
}

/** Give the person a grade from the sheet's today, as their editor's save would. */
export function useInlineGrade(sheet: string, personId: number) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: (grade: string) => postJson<Person>(`${peoplePath(sheet)}/${personId}/grade`, { user, grade }),
    // a grade moves the dues of the person's claims as well as the person
    onSuccess: () =>
      Promise.all([
        client.invalidateQueries({ queryKey: ['people', sheet] }),
        client.invalidateQueries({ queryKey: ['claims', sheet] }),
      ]),
  });
}

/** Retire the person from a date ('' takes the sheet's today). */
export function useRetirePerson(sheet: string, personId: number) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: (date: string) => postJson<Person>(`${peoplePath(sheet)}/${personId}/retire`, { user, date }),
    onSuccess: () => {
      // a retired member's share no longer counts toward a pool's total
      void client.invalidateQueries({ queryKey: ['pools', sheet] });
      return client.invalidateQueries({ queryKey: ['people', sheet] });
    },
  });
}

/** Unretire the person on the sheet's today. */
export function useUnretirePerson(sheet: string, personId: number) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: () => postJson<Person>(`${peoplePath(sheet)}/${personId}/unretire`, { user }),
    onSuccess: () => {
      // an unretired member's share counts toward a pool's total again
      void client.invalidateQueries({ queryKey: ['pools', sheet] });
      return client.invalidateQueries({ queryKey: ['people', sheet] });
    },
  });
}

/** Put the person on hold from a date ('' takes the sheet's today) to an optional to-date ('' open-ended). */
export function useHoldPerson(sheet: string, personId: number) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: (f: { from: string; to: string }) =>
      postJson<Person>(`${peoplePath(sheet)}/${personId}/hold`, { user, ...f }),
    onSuccess: () => client.invalidateQueries({ queryKey: ['people', sheet] }),
  });
}

/** Flag the person (a steward only) with a reason until a date (YYYY-MM-DD, inclusive). */
export function useFlagPerson(sheet: string, personId: number) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: (f: { reason: string; until: string }) =>
      postJson<Person>(`${peoplePath(sheet)}/${personId}/flag`, { user, ...f }),
    onSuccess: () => client.invalidateQueries({ queryKey: ['people', sheet] }),
  });
}

/** Name the person's approver (blank names none): they may approve or reject the person's PENDING claims. */
export function useSetApprover(sheet: string, personId: number) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: (approver: string) =>
      postJson<Person>(`${peoplePath(sheet)}/${personId}/approver`, { user, approver }),
    onSuccess: () => client.invalidateQueries({ queryKey: ['people', sheet] }),
  });
}

/** Name another person on the sheet (by id) as this person's patron. */
export function useAddPatron(sheet: string, personId: number) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: (patronId: number) => postJson<Person>(`${peoplePath(sheet)}/${personId}/patrons`, { user, patronId }),
    onSuccess: () => client.invalidateQueries({ queryKey: ['people', sheet] }),
  });
}

/** Add an alias (another name the person is known by); the server refuses a blank one, or one equal
 *  (as names are compared) to any name or alias on the sheet. */
export function useAddAlias(sheet: string, personId: number) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: (alias: string) => postJson<Person>(`${peoplePath(sheet)}/${personId}/aliases`, { user, alias }),
    onSuccess: () => client.invalidateQueries({ queryKey: ['people', sheet] }),
  });
}

/** Merge the person into another (by id): a steward's action. The merged person leaves the sheet,
 *  their claims, pool places and patrons going to the other, so everything the sheet shows is re-read. */
export function useMergePerson(sheet: string, personId: number) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: (intoId: number) => postJson<Person>(`${peoplePath(sheet)}/${personId}/merge`, { user, intoId }),
    onSuccess: () => client.invalidateQueries({ predicate: (q) => sheetData(q.queryKey, sheet) }),
  });
}

/** Undo the last merge into the person (a steward's action, by the steward who made it, on the
 *  sheet-today it was made): the merged person is back with the claims that came from them and their
 *  own aliases, so everything the sheet shows is re-read. */
export function useUndoMerge(sheet: string, personId: number) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: () => postJson<void>(`${peoplePath(sheet)}/${personId}/merge-undo`, { user }),
    onSuccess: () => client.invalidateQueries({ predicate: (q) => sheetData(q.queryKey, sheet) }),
  });
}

/** Transfer the person to another sheet (by id): a steward's action. The person leaves this sheet,
 *  with their claims, patron links and pool places, so everything the sheet shows is re-read. */
export function useTransferPerson(sheet: string, personId: number) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: (toSheetId: string) =>
      postJson<void>(`${peoplePath(sheet)}/${personId}/transfer`, { user, toSheetId }),
    onSuccess: () => client.invalidateQueries({ predicate: (q) => sheetData(q.queryKey, sheet) }),
  });
}

/** Undo the transfer that brought the person to this sheet (a steward's action, on the day they
 *  arrived): they go back to the sheet they came from, so everything the sheet shows is re-read. */
export function useUndoTransfer(sheet: string, personId: number) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: () => postJson<void>(`${peoplePath(sheet)}/${personId}/transfer-undo`, { user }),
    onSuccess: () => client.invalidateQueries({ predicate: (q) => sheetData(q.queryKey, sheet) }),
  });
}

/** Swap the person with the one above (`up`) or below (`down`) them in the list. The list order is
 *  the order of every list-ordered action and of the rollup lines, so everything the sheet shows is re-read. */
export function useMovePerson(sheet: string, personId: number) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: (direction: 'up' | 'down') =>
      postJson<Person>(`${peoplePath(sheet)}/${personId}/move`, { user, direction }),
    onSuccess: () => client.invalidateQueries({ predicate: (q) => sheetData(q.queryKey, sheet) }),
  });
}

/** Start or stop watching the person as the signed-in user (a toggle). */
export function useToggleWatch(sheet: string, personId: number) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: () => postJson<Person>(`${peoplePath(sheet)}/${personId}/watch`, { user }),
    onSuccess: () => client.invalidateQueries({ queryKey: ['people', sheet] }),
  });
}

/** How many of the selected people a bulk grade changed and how many it refused. */
export type BulkGradeResult = { changed: number; refused: number };

/** Give the selected people a grade from a date ('' takes the sheet's today): the server changes each
 *  that can be, in list order, as their own editor would. */
export function useBulkGrade(sheet: string) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: (f: { ids: number[]; grade: string; from: string }) =>
      postJson<BulkGradeResult>(`${peoplePath(sheet)}/bulk-grade`, { user, ...f }),
    // a grade moves the dues of the person's claims as well as the person
    onSettled: () =>
      Promise.all([
        client.invalidateQueries({ queryKey: ['people', sheet] }),
        client.invalidateQueries({ queryKey: ['claims', sheet] }),
      ]),
  });
}

/** How many of the selected people a bulk retire retired and how many it refused. */
export type BulkRetireResult = { retired: number; refused: number };

/** Retire the selected people from a date ('' takes the sheet's today): the server retires each that
 *  can be, in list order, as the row's retire would. */
export function useBulkRetire(sheet: string) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: (f: { ids: number[]; date: string }) =>
      postJson<BulkRetireResult>(`${peoplePath(sheet)}/bulk-retire`, { user, ...f }),
    // a retired member's share no longer counts toward a pool's total, nor their claims in live totals
    onSettled: () =>
      Promise.all([
        client.invalidateQueries({ queryKey: ['people', sheet] }),
        client.invalidateQueries({ queryKey: ['pools', sheet] }),
        client.invalidateQueries({ queryKey: ['claims', sheet] }),
      ]),
  });
}

/** The person on the sheet who has the user's name, by name or alias, as names are compared
 *  (trimmed, lower-cased); undefined when none. */
export function personNamed(people: Person[], user: string): Person | undefined {
  const key = user.trim().toLowerCase();
  if (key === '') return undefined;
  const keyOf = (name: string) => name.trim().toLowerCase();
  return people.find((p) => keyOf(p.name) === key || p.aliases.some((a) => keyOf(a) === key));
}

/** How many of the selected people a bulk hold held and how many it refused. */
export type BulkHoldResult = { held: number; refused: number };

/** Hold the selected people from a date ('' takes the sheet's today) to an optional to-date ('' open-ended):
 *  the server holds each that can be, in list order, as the row's hold would. */
export function useBulkHold(sheet: string) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: (f: { ids: number[]; from: string; to: string }) =>
      postJson<BulkHoldResult>(`${peoplePath(sheet)}/bulk-hold`, { user, ...f }),
    onSettled: () => client.invalidateQueries({ queryKey: ['people', sheet] }),
  });
}
