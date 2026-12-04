import { useMutation, useQuery } from '@tanstack/react-query';
import { getJson, HttpError, postJson, putJson } from '../../api/http';
import { queryClient } from '../../query/queryClient';

/** A grade code: A, B, C or one added to the sheet (one to three capital letters). */
export type Grade = string;
/** The grades every sheet has; a sheet's full list (with those added to it) is useGradeCodes. */
export const GRADES = ['A', 'B', 'C'] as const;

/**
 * A person on the sheet as the server reports it; `version` moves on with every save. A person
 * with a retirement date (`retiredFrom`) counts as retired at once, whatever the date.
 */
/** A past retirement: from its date to the day the person was unretired. */
export type Retirement = { from: string; to: string };

export type Person = {
  id: number;
  name: string;
  /** The grade in force on the sheet's today. */
  grade: Grade;
  /** The person's own terms in days in force on the sheet's today; null for none (their grade's or the sheet's apply). */
  terms: number | null;
  /** The person's own terms in days from the beginning of time; null for none. */
  ownTerms: number | null;
  /** Every grade recorded, each applying from its from-date (null: the beginning of time). */
  grades: GradeFrom[];
  version: number;
  retired: boolean;
  retiredFrom: string | null;
  /** Whether the retirement date is reached on the sheet's today: their OPEN and PENDING claims,
   *  unbound by a statement, then count in no live total. */
  retirementReached: boolean;
  /** The person's past retirements by from-date, each from its date to the day they were
   *  unretired: a claim dated after the from and before the to is refused. */
  pastRetirements: Retirement[];
  /** Whether the person has any hold, whatever its dates. */
  held: boolean;
  /** The person's holds, by from-date: while one is in force on the sheet's today they get no
   *  cut in the pools (their claims still count in every total). */
  holds: Hold[];
  /** The names of the person's patrons, sorted. */
  patrons: string[];
  /** Whether the signed-in user watches the person. */
  watched: boolean;
  /** The person's contact, lower-cased; null for none. */
  contact: string | null;
  /** The person's tags, sorted; empty when none. */
  tags: string[];
  /** One per SNAPSHOT written for the person, oldest first: the day being left as the sheet's
   *  today changed, and their due-total on it as shown (n/a: none). */
  snapshots: Snapshot[];
  /** The person's aliases, sorted as names are compared. */
  aliases: string[];
  /** The person's patrons, sorted by name, each with their share (two decimals) of 100.00:
   *  split equally in the order they were named, the remainder to the first-named. */
  patronShares: PatronShare[];
  /** Whether the person's name or an alias is used, as a name or alias, on another sheet of the
   *  sheet's tree (its ancestors and descendants): every edit of them is refused until it renames
   *  them to a name that does not clash. */
  clashing: boolean;
  /** The sheet the person came from by a transfer; null for anyone not transferred. */
  origin: string | null;
  /** Whether the person is the signed-in user: the one with the user's name or alias, compared
   *  as names are. */
  me: boolean;
  /** The reason the person is flagged while the flag is in force on the sheet's today; null
   *  otherwise (only a steward may then open their claims). */
  flag: string | null;
  /** The user who may approve or reject the person's PENDING claims as a steward may; null for none. */
  approver: string | null;
};
/** A patron by name with their share of a person's 100.00 (two decimals) and their grade in force on the sheet's today. */
export type PatronShare = { name: string; share: string; grade: string | null };
/** A hold on a person from `from` to `to` (null: open ended), both inclusive (yyyy-mm-dd). */
export type Hold = { from: string; to: string | null };
/** The person form: `grade` applies from `gradeFrom` (blank: the sheet's today; a person's first
 *  grade applies from the beginning of time). */
/** A grade recorded for a person, applying from `from` (null: the beginning of time). */
export type GradeFrom = { from: string | null; grade: Grade };

/**
 * The person's grade in force on a date (yyyy-mm-dd): the one recorded with the latest from-date on
 * or before it, the first applying from the beginning of time; '' for no person.
 */
export function gradeOn(person: Pick<Person, 'grades'> | undefined, date: string): string {
  let best: GradeFrom | undefined;
  for (const g of person?.grades ?? []) {
    if (g.from !== null && g.from > date) continue;
    if (!best || (best.from ?? '') <= (g.from ?? '')) best = g;
  }
  return best?.grade ?? '';
}

/** `terms`: the person's own terms in days (blank: none), from `termsFrom` (blank: the beginning of time); `contact`: blank for none; `tags`: comma
 *  separated (blank: none), trimmed, lower-cased and repeats dropped by the server. */
/** A SNAPSHOT written for a person: the day being left and their due-total on it. */
export type Snapshot = { day: string; dueTotal: string };

export type PersonInput = { name: string; grade: Grade; gradeFrom: string; terms: string; termsFrom: string; contact: string; tags?: string };

const peoplePath = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}/people`;
const peopleKey = (sheetId: string) => ['sheet', sheetId, 'people'];

/** The query of the sheet's people in list order (by position), under ['sheet', id, 'people']. */
export const peopleQuery = (sheetId: string) => ({
  queryKey: peopleKey(sheetId),
  queryFn: () => getJson<Person[]>(peoplePath(sheetId)),
});

/** The sheet's people in list order (by position), under ['sheet', id, 'people']. */
export function usePeople(sheetId: string) {
  return useQuery(peopleQuery(sheetId));
}

/** The person as the store holds them now: the sheet's people are re-read first. */
export async function freshPerson(sheetId: string, id: number): Promise<Person | undefined> {
  await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
  const all = await queryClient.fetchQuery({
    queryKey: peopleKey(sheetId),
    queryFn: () => getJson<Person[]>(peoplePath(sheetId)),
  });
  return all.find((p) => p.id === id);
}

/** An edit refused because someone else saved the person after the editor loaded it. */
export const isStale = (error: unknown) => error instanceof HttpError && error.status === 412;

/**
 * Add a person (id null) or save an existing one. A save sends the version the editor loaded and
 * is refused (412) once someone else has saved the person since.
 */
export function useSavePerson(sheetId: string) {
  return useMutation({
    mutationFn: ({ id, version, input }: { id: number | null; version: number | null; input: PersonInput }) =>
      id === null
        ? postJson<Person>(peoplePath(sheetId), input)
        : putJson<Person>(`${peoplePath(sheetId)}/${id}`, { ...input, version }),
    onSuccess: async () => {
      // a person's tags join the sheet's tags, so the tag totals are fetched afresh too
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId, 'claims', 'tags'] });
    },
  });
}

/** Retire the person from a date (blank: the sheet's today). */
export function useRetirePerson(sheetId: string, personId: number) {
  return useMutation({
    mutationFn: (date: string) => postJson<Person>(`${peoplePath(sheetId)}/${personId}/retire`, { date }),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });
}

/** Unretire a retired person on the sheet's today; anyone not retired is refused (422). Their
 *  claims count in the live totals again, so everything under the sheet is fetched afresh. */
export function useUnretirePerson(sheetId: string, personId: number) {
  return useMutation({
    mutationFn: () => postJson<Person>(`${peoplePath(sheetId)}/${personId}/unretire`, {}),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });
}

/** Swap the person with the one above ('up') or below ('down') them in the list; the top person
 *  moving up, or the bottom one down, is refused (409). Everything in list order follows. */
export function useMovePerson(sheetId: string, personId: number) {
  return useMutation({
    mutationFn: (direction: 'up' | 'down') =>
      postJson<void>(`${peoplePath(sheetId)}/${personId}/move`, { direction }),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });
}

/** Add a hold on the person from a date (blank: the sheet's today) to an optional to-date (blank:
 *  open ended); a date not yyyy-mm-dd, or a to-date before the from-date, is refused (400). */
export function useHoldPerson(sheetId: string, personId: number) {
  return useMutation({
    mutationFn: (hold: { from: string; to: string }) => postJson<Person>(`${peoplePath(sheetId)}/${personId}/hold`, hold),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });
}

/** A steward flags the person with a reason until a date (blank: the sheet's today); anyone else
 *  (403) or a blank reason (400) is refused. */
export function useFlagPerson(sheetId: string, personId: number) {
  return useMutation({
    mutationFn: (flag: { reason: string; until: string }) => postJson<Person>(`${peoplePath(sheetId)}/${personId}/flag`, flag),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });
}

/** Names the user who may approve or reject the person's PENDING claims (blank: none); a name
 *  with spaces (400) or a viewer (403) is refused. */
export function useSetApprover(sheetId: string, personId: number) {
  return useMutation({
    mutationFn: (user: string) => postJson<Person>(`${peoplePath(sheetId)}/${personId}/approver`, { user }),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });
}

/** Name another person on the sheet as the person's patron; themselves or someone already their
 *  patron is refused (409). */
export function useAddPatron(sheetId: string, personId: number) {
  return useMutation({
    mutationFn: (patronId: number) => postJson<Person>(`${peoplePath(sheetId)}/${personId}/patrons`, { patronId }),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
    },
  });
}

/** Give the person an alias; a blank one (400), or one equal to any name or alias on the sheet
 *  (409), is refused. */
export function useAddAlias(sheetId: string, personId: number) {
  return useMutation({
    mutationFn: (alias: string) => postJson<Person>(`${peoplePath(sheetId)}/${personId}/aliases`, { alias }),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
    },
  });
}

/** Start (true) or stop (false) watching the person as the signed-in user. */
export function useWatchPerson(sheetId: string, personId: number) {
  return useMutation({
    mutationFn: (on: boolean) => postJson<Person>(`${peoplePath(sheetId)}/${personId}/watch`, { on }),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
    },
  });
}

export type BulkGradeResult = { changed: number };

/** Give the selected people a grade from a date (blank: the sheet's today) together, each in list
 *  order exactly as the person form would; the server reports how many were changed. A from-date
 *  not yyyy-mm-dd is refused (400) and nothing changes. */
export function useBulkGrade(sheetId: string) {
  return useMutation({
    mutationFn: (req: { personIds: number[]; grade: Grade; from: string }) =>
      postJson<BulkGradeResult>(`${peoplePath(sheetId)}/bulk-grade`, req),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });
}

export type BulkRetireResult = { retired: number };

/** Retire the selected people from a date (blank: the sheet's today) together, each in list order
 *  exactly as the row's retire would; the server reports how many were retired. A date not
 *  yyyy-mm-dd is refused (400) and nothing changes. */
export function useBulkRetire(sheetId: string) {
  return useMutation({
    mutationFn: (req: { personIds: number[]; date: string }) =>
      postJson<BulkRetireResult>(`${peoplePath(sheetId)}/bulk-retire`, req),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });
}

export type BulkHoldResult = { held: number };

/** Hold the selected people from a date (blank: the sheet's today) to an optional to-date
 *  together, each in list order exactly as the row's hold would; the server reports how many were
 *  held. A date not yyyy-mm-dd, or a to-date before the from-date, is refused (400) and nothing
 *  changes. */
export function useBulkHold(sheetId: string) {
  return useMutation({
    mutationFn: (req: { personIds: number[]; from: string; to: string }) =>
      postJson<BulkHoldResult>(`${peoplePath(sheetId)}/bulk-hold`, req),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });
}

/** The row's grade select: record the grade from the sheet's today exactly as the person form
 *  would, sending the version the row showed; refused as the form's save would be (a version no
 *  longer current: 412). Every figure under the sheet may move, so it is all fetched afresh. */
export function useInlineGrade(sheetId: string, personId: number) {
  return useMutation({
    mutationFn: (req: { grade: Grade; version: number }) =>
      postJson<Person>(`${peoplePath(sheetId)}/${personId}/grade`, req),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });
}
