import { asUser, currentAsOf, getJson, getJsonNow } from '../../api/http';
import type { Sheet } from '../sheet/sheet';
import type { Person } from '../people/people';
import { claimDueCents, counts } from '../claims/claims';
import type { Claim } from '../claims/claims';
import { showDue } from '../rates/rates';
import type { Rate } from '../rates/rates';
import { floorCents, lateTerms as lateTermsOf, policyVersionOn } from '../settings/settings';
import type { PolicyVersion, Settings } from '../settings/settings';

const base = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}`;

/** The sheet's policy versions as CSV lines, oldest first: each with how many of the sheet's claims
 *  are under it (the version in force on their date) and the due of those of them that count
 *  (OPEN, PENDING and SETTLED), added up, as each claim's row shows it. */
export async function policyLines(sheetId: string, user: string): Promise<string[][]> {
  const asOf = currentAsOf();
  const get = asOf === '' ? getJsonNow : getJson;
  const [sheet, versions, people, claims, rates, settings] = await Promise.all([
    get<Sheet>(base(sheetId), asUser(user)),
    get<PolicyVersion[]>(`${base(sheetId)}/policy`, asUser(user)),
    get<Person[]>(`${base(sheetId)}/people`, asUser(user)),
    get<Claim[]>(`${base(sheetId)}/claims`, asUser(user)),
    get<Rate[]>(`${base(sheetId)}/rates`, asUser(user)),
    get<Settings>(`${base(sheetId)}/settings`, asUser(user)),
  ]);
  const today = asOf !== '' ? asOf : sheet.today;
  const floor = floorCents(settings);
  const late = lateTermsOf(settings, today);
  const grades = new Map(people.map((p) => [p.id, p.grades]));
  const totals = new Map<number, bigint>();
  for (const c of claims) {
    if (!counts(c)) continue;
    const due = claimDueCents(c, rates, grades.get(c.personId) ?? [], floor, late);
    if (due === undefined) continue;
    const v = policyVersionOn(settings, c.date);
    totals.set(v, (totals.get(v) ?? 0n) + due);
  }
  const lines = [['version', 'from', 'key', 'value', 'claims', 'due-total']];
  for (const v of versions) {
    lines.push([String(v.version), v.from ?? '', v.key, v.value ?? '', String(v.claims), showDue(totals.get(v.version) ?? 0n)]);
  }
  return lines;
}
