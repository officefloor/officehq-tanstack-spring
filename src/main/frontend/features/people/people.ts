import { hundredths, roundCents } from '../rates/rates';
import { useQuery } from '@tanstack/react-query';
import { asUser, getJson, postJson, putJson } from '../../api/http';
import { useCurrentUser } from '../session/session';
import { sheetKey } from '../sheet/sheet';


/** A grade a person was given, in force from its from-date (YYYY-MM-DD; null: from the beginning of
 *  time) until their next later one. */
export type GradeFrom = { grade: string; from: string | null };

/** A person on a sheet, as the store holds them. */
export type Person = {
  id: number; name: string; version: number;
  /** The grade in force on the sheet's today (as the server last read it; see gradeOn). */
  grade: string;
  /** Every grade they were given: the first (no from-date) first, then by from-date. */
  grades: GradeFrom[];
  /** How many statements were taken for them, and the last one's due-total (null: none or n/a) and date. */
  statementCount: number; statedTotal: string | null; statementDate: string | null;
  /** Retired once a retirement date is set, whatever the date; claims dated after it are refused. */
  retired: boolean; retiredFrom: string | null;
  /** Their past retirements, each from its from-date to the day they were unretired, by from-date;
   *  a claim dated after the from and before the to of one is refused. */
  retirements: Retirement[];
  /** Their snapshot lines, oldest first: one per SNAPSHOT written for them when the sheet's today
   *  changed, with the day being left and their due-total then (null: n/a). */
  snapshots?: SnapshotLine[];
  /** Their statements still standing (own and carried), oldest first by date, then as taken. */
  statementLines?: StatementLine[];
  /** Whether they have any hold, whatever its dates. */
  held: boolean;
  /** Their holds, by from-date: while one covers a claim's date, their OPEN claims not bound by a
   *  statement count in no live total. */
  holds: Hold[];
  /** The ids of the people they have named as patrons, in the order named. */
  patronIds: number[];
  /** Whether the signed-in user watches them. */
  watched: boolean;
  /** Their own terms in days in force on the sheet's today (null: none): a claim created for them is
   *  due by its date plus those in force on its date, ahead of their grade's terms and the sheet's. */
  terms: number | null;
  /** Their contact, trimmed and lower-cased (null: none); no two people on a sheet share one. */
  contact: string | null;
  /** Their tags: lower-cased, without repeats, sorted; empty when none. A claim counts in a tag's
   *  total when it or its person carries the tag. */
  tags?: string[];
  /** The other names they go by, as added; unique on the sheet among names and aliases. */
  aliases: string[];
  /** Whether their name or an alias is already a name or alias on another sheet of the tree. */
  clashing?: boolean;
  /** The sheet they were transferred from (null: never transferred). */
  origin?: string | null;
  /** A steward's flag: its reason and last day in force (YYYY-MM-DD; both null: never flagged). */
  flagReason?: string | null;
  flagUntil?: string | null;
  /** The user who may approve or reject their PENDING claims as a steward may (null: none). */
  approver?: string | null;
};
/** A hold on a person, from its from-date to its to-date (YYYY-MM-DD, both inclusive; null: no end). */
export type Hold = { from: string; to: string | null };

/** `version` is the version of the person the editor loaded; a save from an older one is refused.
 *  `gradeFrom` (YYYY-MM-DD) is the date the grade applies from; blank takes the sheet's today, and an
 *  edit leaving the grade as in force on the sheet's today with it blank records no grade. `terms` is
 *  the person's own terms in days; blank for none (the server refuses anything but a whole number).
 *  `termsFrom` (YYYY-MM-DD) is the date an edit records the terms from, keeping those already
 *  recorded; blank records them from the beginning of time (ignored when adding). */
export type PersonInput = { name: string; grade: string; gradeFrom: string; terms: string; termsFrom: string; contact: string; tags: string; version?: number };

/** The person's grade in force on a date (YYYY-MM-DD): the one with the latest from-date on or before
 *  it, the first grade applying from the beginning of time. */
export function gradeOn(grades: GradeFrom[], date: string): string {
  let best: GradeFrom | undefined;
  for (const g of grades) {
    if (g.from !== null && g.from > date) continue;
    if (best === undefined || (best.from ?? '') <= (g.from ?? '')) best = g;
  }
  return best?.grade ?? '';
}

/** A person's name as the screen shows it: `<name> (<grade in force on the day>)`. */
export function nameWithGrade(p: Pick<Person, 'name' | 'grade' | 'grades'>, today: string): string {
  return `${p.name} (${today !== '' ? gradeOn(p.grades, today) : p.grade})`;
}

const request = (p: PersonInput) => ({
  ...p,
  gradeFrom: p.gradeFrom.trim() === '' ? null : p.gradeFrom.trim(),
  terms: p.terms.trim() === '' ? null : p.terms.trim(),
  termsFrom: p.termsFrom.trim() === '' ? null : p.termsFrom.trim(),
  contact: p.contact.trim() === '' ? null : p.contact.trim(),
});

/** Under the sheet's key, so loading the sheet re-reads its people. */
export const peopleKey = (sheetId: string) => [...sheetKey(sheetId), 'people'] as const;

const base = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}/people`;

export function addPerson(sheetId: string, p: PersonInput, user: string): Promise<Person> {
  return postJson<Person>(base(sheetId), request(p), asUser(user));
}

export function updatePerson(sheetId: string, id: number, p: PersonInput, user: string): Promise<Person> {
  return putJson<Person>(`${base(sheetId)}/${id}`, request(p), asUser(user));
}

/** Records the grade chosen on the person's row from the sheet's today, as the person form would;
 *  refused when the person changed since the row loaded them (`version`). */
export function gradePerson(sheetId: string, id: number, grade: string, version: number, user: string): Promise<Person> {
  return postJson<Person>(`${base(sheetId)}/${id}/grade`, { grade, version }, asUser(user));
}

/** Takes a statement for the person: records their due-total and binds their counting claims; as of
 *  a date (on or before the sheet's today) when one is given (blank: now). */
export function takeStatement(sheetId: string, id: number, user: string, asOf = ''): Promise<unknown> {
  return postJson<unknown>(`${base(sheetId)}/${id}/statement`, asOf ? { asOf } : {}, asUser(user));
}

/** Cancels the person's last statement (a steward only): the claims it bound are live again. */
export function cancelStatement(sheetId: string, id: number, user: string): Promise<unknown> {
  return postJson<unknown>(`${base(sheetId)}/${id}/statement/cancel`, {}, asUser(user));
}

/** A snapshot line: the day being left (YYYY-MM-DD; null: no today yet) and the due-total then (null: n/a). */
/** A statement still standing: its date and the due-total it recorded (null: n/a). */
export type StatementLine = { date: string; dueTotal: string | null };

export type SnapshotLine = { day: string | null; dueTotal: string | null };

/** A past retirement: from its from-date to the day the person was unretired (YYYY-MM-DD). */
export type Retirement = { from: string; to: string };

/** Unretires a retired person on the sheet's today; anyone not retired is refused. */
export function unretirePerson(sheetId: string, id: number, user: string): Promise<Person> {
  return postJson<Person>(`${base(sheetId)}/${id}/unretire`, {}, asUser(user));
}

/** Retires the person from a date (blank takes the sheet's today). */
export function retirePerson(sheetId: string, id: number, date: string, user: string): Promise<Person> {
  return postJson<Person>(`${base(sheetId)}/${id}/retire`, { date: date === '' ? null : date }, asUser(user));
}

/** Puts the person on hold from a date (blank: the sheet's today) to a date (blank: no end). */
export function addHold(sheetId: string, id: number, from: string, to: string, user: string): Promise<Person> {
  return postJson<Person>(`${base(sheetId)}/${id}/hold`,
    { from: from === '' ? null : from, to: to === '' ? null : to }, asUser(user));
}

/** Names another person on the sheet as the person's patron (not themselves, not one already named). */
export function addPatron(sheetId: string, id: number, patronId: number, user: string): Promise<Person> {
  return postJson<Person>(`${base(sheetId)}/${id}/patrons`, { patronId }, asUser(user));
}

/** Gives the person another name they go by (not blank; not any name or alias on the sheet). */
export function addAlias(sheetId: string, id: number, alias: string, user: string): Promise<Person> {
  return postJson<Person>(`${base(sheetId)}/${id}/aliases`, { alias }, asUser(user));
}

/** Merges the person into another (a steward only): their claims, aliases, patrons and pool
 *  memberships go to the other, and they leave the sheet. */
export function mergePerson(sheetId: string, id: number, intoId: number, user: string): Promise<Person> {
  return postJson<Person>(`${base(sheetId)}/${id}/merge`, { intoId }, asUser(user));
}

/** Undoes the last merge into the person (only the steward who made it, on the same sheet-today): the
 *  merged person is back at the end of the list with the claims and aliases that came from them. */
export function undoMergePerson(sheetId: string, id: number, user: string): Promise<Person> {
  return postJson<Person>(`${base(sheetId)}/${id}/merge-undo`, {}, asUser(user));
}

/** Transfers the person to another sheet by id (a steward only): they leave this sheet with their
 *  grades, terms, contact, aliases and claims. */
export function transferPerson(sheetId: string, id: number, toSheetId: string, user: string): Promise<void> {
  return postJson<void>(`${base(sheetId)}/${id}/transfer`, { toSheetId }, asUser(user));
}

/** Undoes the person's transfer to this sheet (a steward only, on the sheet-today they arrived): they
 *  are transferred back to the sheet they came from. */
export function undoTransferPerson(sheetId: string, id: number, user: string): Promise<void> {
  return postJson<void>(`${base(sheetId)}/${id}/transfer-undo`, {}, asUser(user));
}

/** Names compared as the sheet compares them: trimmed, ignoring case. */
export function compareNames(a: string, b: string): number {
  const x = a.trim().toLowerCase();
  const y = b.trim().toLowerCase();
  return x < y ? -1 : x > y ? 1 : a < b ? -1 : a > b ? 1 : 0;
}

/** The person's aliases as the row shows them: sorted as names are compared, comma separated. */
export function showAliases(p: Person): string {
  return [...(p.aliases ?? [])].sort(compareNames).join(', ');
}

/** Swaps the person with the one above (up) or below (down) them in the list; the top person cannot
 *  move up nor the bottom one down. */
export function movePerson(sheetId: string, id: number, direction: 'up' | 'down', user: string): Promise<void> {
  return postJson<void>(`${base(sheetId)}/${id}/move`, { direction }, asUser(user));
}

/** The person's flag reason while it is in force on the day (on or before its until-date); blank
 *  otherwise. While in force only a steward may open their claims. */
export function flagShown(p: Person, today: string): string {
  return p.flagReason && p.flagUntil && today <= p.flagUntil ? p.flagReason : '';
}

/** Names the user who may approve or reject the person's PENDING claims (blank: none). */
export function setPersonApprover(sheetId: string, id: number, approver: string, user: string): Promise<Person> {
  return postJson<Person>(`${base(sheetId)}/${id}/approver`, { user: approver.trim() }, asUser(user));
}

/** A steward flags the person with a reason until a date (blank: the sheet's today). */
export function flagPerson(sheetId: string, id: number, reason: string, until: string, user: string): Promise<Person> {
  return postJson<Person>(`${base(sheetId)}/${id}/flag`, { reason, until: until.trim() === '' ? null : until.trim() }, asUser(user));
}

/** Starts (on) or stops the signed-in user watching the person. */
export function watchPerson(sheetId: string, id: number, on: boolean, user: string): Promise<Person> {
  return postJson<Person>(`${base(sheetId)}/${id}/watch`, { on }, asUser(user));
}

/** The claims that count in live totals for their people: a deferred claim is left out, and a
 *  retired person's OPEN and PENDING claims from the day the sheet's today reaches their retirement
 *  date, unless a statement binds them. A hold (a person's or a claim's) takes nothing out of any
 *  total; it only takes the person's cut in the pools. */
export function liveClaims<C extends { personId: number; status: string; date: string; stated: boolean; deferred?: boolean; held?: boolean }>(
  claims: C[], people: Person[], today: string): C[] {
  const byId = new Map(people.map((p) => [p.id, p]));
  return claims.filter((c) => {
    if (c.deferred) return false;
    if (c.status !== 'OPEN' && c.status !== 'PENDING') return true;
    if (c.stated) return true;
    const person = byId.get(c.personId);
    return !(person?.retiredFrom != null && today !== '' && person.retiredFrom <= today);
  });
}

/** The claims that count in their people's claimed (and the claimed-total): as liveClaims. */
export function claimedClaims<C extends { personId: number; status: string; date: string; stated: boolean; deferred?: boolean; held?: boolean }>(
  claims: C[], people: Person[], today: string): C[] {
  return liveClaims(claims, people, today);
}

/** The sheet's people, in list order (by position; a new person goes to the end). */
export function usePeople(sheetId: string) {
  const [user] = useCurrentUser();
  return useQuery({
    queryKey: peopleKey(sheetId),
    queryFn: () => getJson<Person[]>(base(sheetId), asUser(user)),
    enabled: sheetId !== '' && user !== '',
  });
}

/** The date (YYYY-MM-DD) `days` days before another. */
function daysBefore(date: string, days: number): string {
  const d = new Date(`${date}T00:00:00Z`);
  d.setUTCDate(d.getUTCDate() - days);
  return d.toISOString().slice(0, 10);
}

/** A person's patrons' shares in hundredths of a percent, in the order named: 100.00 split equally,
 *  each share rounded half to even to two decimals, the remainder (100.00 minus the shares added up)
 *  going to the first-named patron. */
export function patronShares(person: Person): { patronId: number; share: bigint }[] {
  const n = BigInt(person.patronIds.length);
  if (n === 0n) return [];
  // 10000 hundredths split n ways, rounded half to even.
  let each = 10000n / n;
  const rest = 10000n % n;
  if (rest * 2n > n || (rest * 2n === n && each % 2n === 1n)) each += 1n;
  const remainder = 10000n - each * n;
  return person.patronIds.map((patronId, i) => ({ patronId, share: i === 0 ? each + remainder : each }));
}

/** A person's backing in cents on the sheet's today: for each patron, their SETTLED claims dated within
 *  the 90 days up to and including today, each at the due fixed when it was settled, added up (their
 *  figure), times the patron's share ÷ 100; summed over the patrons and rounded half to even (0 with none). */
export function backingCents<C extends { personId: number; status: string; date: string; settledDue: string | null }>(
  person: Person, claims: C[], today: string): bigint {
  if (today === '') return 0n;
  const since = daysBefore(today, 89);
  const figures = new Map<number, bigint>();
  for (const c of claims) {
    if (c.status === 'SETTLED' && c.settledDue != null && since <= c.date && c.date <= today) {
      figures.set(c.personId, (figures.get(c.personId) ?? 0n) + hundredths(c.settledDue));
    }
  }
  // Cents × hundredths of a percent is in 1/10000 of a cent.
  const product = patronShares(person)
    .reduce((sum, s) => sum + (figures.get(s.patronId) ?? 0n) * s.share, 0n);
  return roundCents(product, false);
}

/** Whether a person is active on the sheet's today: they have an OPEN or PENDING claim that counts
 *  (see liveClaims) dated within the 30 days up to and including today. */
export function isActive<C extends { personId: number; status: string; date: string; stated: boolean; deferred?: boolean }>(
  person: Person, claims: C[], today: string): boolean {
  if (today === '') return false;
  const since = daysBefore(today, 29);
  return liveClaims(claims.filter((c) => c.personId === person.id), [person], today).some(
    (c) => (c.status === 'OPEN' || c.status === 'PENDING') && since <= c.date && c.date <= today);
}

/** How many of the selected people a bulk grade changed. */
export type BulkGradeResult = { changed: number };

/** Gives each selected person the grade from a date (blank: the sheet's today), in list order, as
 *  the person form would. */
export function bulkGradePeople(sheetId: string, ids: number[], grade: string, from: string, user: string): Promise<BulkGradeResult> {
  return postJson<BulkGradeResult>(`${base(sheetId)}/grade`,
    { ids, grade, from: from.trim() === '' ? null : from.trim() }, asUser(user));
}

/** How many of the selected people a bulk retire retired. */
export type BulkRetireResult = { retired: number };

/** Retires each selected person from a date (blank: the sheet's today), in list order, as the
 *  row's retire would. */
export function bulkRetirePeople(sheetId: string, ids: number[], date: string, user: string): Promise<BulkRetireResult> {
  return postJson<BulkRetireResult>(`${base(sheetId)}/retire`,
    { ids, date: date.trim() === '' ? null : date.trim() }, asUser(user));
}

/** How many of the selected people a bulk hold held. */
export type BulkHoldResult = { held: number };

/** Holds each selected person from a date (blank: the sheet's today) to a date (blank: no end), in
 *  list order, as the row's hold would. */
export function bulkHoldPeople(sheetId: string, ids: number[], from: string, to: string, user: string): Promise<BulkHoldResult> {
  return postJson<BulkHoldResult>(`${base(sheetId)}/hold`,
    { ids, from: from.trim() === '' ? null : from.trim(), to: to.trim() === '' ? null : to.trim() }, asUser(user));
}

/** How many people an import added. */
export type ImportResult = { added: number; updated: number };

/** Adds a person per pasted line (name,grade,terms,contact), in order, or none when any line is refused. */
export function importPeople(sheetId: string, text: string, user: string): Promise<ImportResult> {
  return postJson<ImportResult>(`${base(sheetId)}/import`, { text }, asUser(user));
}
