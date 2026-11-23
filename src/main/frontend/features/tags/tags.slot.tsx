import { SheetMain } from '../../slots/defs/sheetMain';
import { countsFor, useClaims, useSheetTags } from '../claims/claims';
import type { Claim } from '../claims/claims';
import { usePeople } from '../people/people';
import type { Person } from '../people/people';
import { countingFigure, showHundredths, useFloor, useRateOn } from '../rates/rates';
import type { FloorOn, RateOn } from '../rates/rates';
import { useLate, withLate } from '../terms/terms';
import type { Late } from '../terms/terms';

/** A tag's due-total: the figures (late charges and floors included, as the claims show them) of the
 *  claims that count which carry the tag, or whose person carries it (counted once); a claim with
 *  two tags counts in both. */
export function tagDue(tag: string, claims: Claim[], people: Person[], rate: RateOn, floor: FloorOn, late: Late): bigint {
  const byId = new Map(people.map((p) => [p.id, p]));
  let total = 0n;
  for (const c of claims) {
    const person = byId.get(c.personId);
    if (person === undefined) continue;
    if (!c.tags.includes(tag) && !(person.tags ?? []).includes(tag)) continue;
    if (!countsFor(c, person)) continue;
    total += withLate(c, countingFigure(c, person, rate, late.roundsBy), late, floor) ?? 0n;
  }
  return total;
}

/** For every tag ever used on the sheet, the due-total of the claims that carry it. */
function TagTotals({ sheetId, user }: { sheetId: string; user: string }) {
  const claims = useClaims(sheetId).data ?? [];
  const used = useSheetTags(sheetId).data ?? [];
  const people = usePeople(sheetId).data ?? [];
  const rate = useRateOn(sheetId);
  const floor = useFloor(sheetId);
  const late = useLate(sheetId, user);
  const tags = [...new Set([...used, ...claims.flatMap((c) => c.tags), ...people.flatMap((p) => p.tags ?? [])])].sort();
  return (
    <section data-testid="tag-totals">
      <h2>Tags</h2>
      <table>
        <thead>
          <tr>
            <th>Tag</th>
            <th>Due total</th>
          </tr>
        </thead>
        <tbody>
          {tags.map((t) => (
            <tr key={t} data-testid={`tag-${t}`}>
              <td>{t}</td>
              <td data-testid={`tag-${t}-due-total`}>{showHundredths(tagDue(t, claims, people, rate, floor, late))}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

export const contribution = SheetMain.fill({ order: 27, Component: TagTotals });
