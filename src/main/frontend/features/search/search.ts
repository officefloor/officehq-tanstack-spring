import { asUser, getJsonNow } from '../../api/http';
import type { Sheet } from '../sheet/sheet';
import { liveClaims, nameWithGrade } from '../people/people';
import type { Person } from '../people/people';
import { cappedCents, personDueCents, shareMovesOf } from '../claims/claims';
import type { Claim } from '../claims/claims';
import { showDue } from '../rates/rates';
import type { Rate } from '../rates/rates';
import { capCents, floorCents, lateTerms } from '../settings/settings';
import type { Settings } from '../settings/settings';
import { personCutCents } from '../pools/pools';
import type { Pool } from '../pools/pools';

const base = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}`;

/** Whether the person's name or one of their aliases contains the text, case ignored. */
function matches(p: Person, text: string): boolean {
  const t = text.trim().toLowerCase();
  return [p.name, ...(p.aliases ?? [])].some((n) => n.toLowerCase().includes(t));
}

/** One sheet's matching people, in list order, as `<sheet id> <name> <due-total>`, each due-total as
 *  that person's row on that sheet shows it (at the sheet's own today, as the store holds it now). */
async function linesOf(sheet: Sheet, text: string, user: string): Promise<string[]> {
  const [people, claims, rates, settings, pools] = await Promise.all([
    getJsonNow<Person[]>(`${base(sheet.id)}/people`, asUser(user)),
    getJsonNow<Claim[]>(`${base(sheet.id)}/claims`, asUser(user)),
    getJsonNow<Rate[]>(`${base(sheet.id)}/rates`, asUser(user)),
    getJsonNow<Settings>(`${base(sheet.id)}/settings`, asUser(user)),
    getJsonNow<Pool[]>(`${base(sheet.id)}/pools`, asUser(user)),
  ]);
  const floor = floorCents(settings);
  const late = lateTerms(settings, sheet.today);
  const cap = capCents(settings, sheet.today);
  const moves = shareMovesOf(liveClaims(claims, people, sheet.today), people, rates, floor, late);
  return people.filter((p) => matches(p, text)).map((p) => {
    const live = liveClaims(claims.filter((c) => c.personId === p.id), [p], sheet.today);
    const due = cappedCents(personDueCents(live, rates, p.grades, sheet.today, floor, late, moves.get(p.id)), cap, personCutCents(pools, p.id), live);
    return `${sheet.id} ${nameWithGrade(p, sheet.today)} ${showDue(due)}`;
  });
}

/** Every person, over the sheet and the other sheets of its tree (its ancestors and descendants),
 *  whose name or an alias contains the text (case ignored): this sheet's people first in list
 *  order, then the other sheets' by sheet id. */
export async function searchTree(sheetId: string, text: string, user: string): Promise<string[]> {
  const [own, others] = await Promise.all([
    getJsonNow<Sheet>(base(sheetId), asUser(user)),
    getJsonNow<Sheet[]>(`${base(sheetId)}/tree`, asUser(user)),
  ]);
  const all = await Promise.all([own, ...others].map((s) => linesOf(s, text, user)));
  return all.flat();
}
