import { asUser, currentAsOf, getJson, getJsonNow } from '../../api/http';
import type { Sheet } from '../sheet/sheet';
import { gradeOn, liveClaims } from '../people/people';
import type { Person } from '../people/people';
import { cappedCents, personDueCents, shareMovesOf } from '../claims/claims';
import type { Claim } from '../claims/claims';
import { showDue } from '../rates/rates';
import type { Rate } from '../rates/rates';
import { capCents, floorCents, lateTerms as lateTermsOf } from '../settings/settings';
import type { Settings } from '../settings/settings';
import { personCutCents } from '../pools/pools';
import type { Pool } from '../pools/pools';

const base = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}`;

/** One sheet's people in list order (retired included), each with their grade and due-total as that
 *  sheet's own list shows them (at its own today; while an as-of date is set, as of then). */
async function sheetLines(sheet: Sheet, user: string, asOf: string): Promise<string[][]> {
  const get = asOf === '' ? getJsonNow : getJson;
  const id = sheet.id;
  const [people, claims, rates, settings, pools] = await Promise.all([
    get<Person[]>(`${base(id)}/people`, asUser(user)),
    get<Claim[]>(`${base(id)}/claims`, asUser(user)),
    get<Rate[]>(`${base(id)}/rates`, asUser(user)),
    get<Settings>(`${base(id)}/settings`, asUser(user)),
    get<Pool[]>(`${base(id)}/pools`, asUser(user)),
  ]);
  const today = asOf !== '' ? asOf : sheet.today;
  const floor = floorCents(settings);
  const lateTerms = lateTermsOf(settings, today);
  const cap = capCents(settings, today);
  const moves = shareMovesOf(liveClaims(claims, people, today), people, rates, floor, lateTerms);
  return people.map((p) => {
    const live = liveClaims(claims.filter((c) => c.personId === p.id), [p], today);
    const due = cappedCents(personDueCents(live, rates, p.grades, today, floor, lateTerms, moves.get(p.id)), cap, personCutCents(pools, p.id), live);
    return [id, p.name, today !== '' ? gradeOn(p.grades, today) : p.grade, showDue(due)];
  });
}

/** The people of the sheet's whole tree (its ancestors and descendants): this sheet first, then
 *  the other sheets of the tree by sheet id, each sheet's people in list order. */
export async function treeLines(sheetId: string, user: string): Promise<string[][]> {
  const [own, others] = await Promise.all([
    getJsonNow<Sheet>(base(sheetId), asUser(user)),
    getJsonNow<Sheet[]>(`${base(sheetId)}/tree`, asUser(user)),
  ]);
  const asOf = currentAsOf();
  const lines = [['sheet', 'name', 'grade', 'due-total']];
  // One sheet at a time: as of a date, each read rebuilds the sheet as of then.
  for (const s of [own, ...[...others].sort((a, b) => (a.id < b.id ? -1 : a.id > b.id ? 1 : 0))]) {
    lines.push(...(await sheetLines(s, user, asOf)));
  }
  return lines;
}
