import { HomePage } from '../../slots/defs/homePage';
import { gradesOf, heldOf, usePeople } from '../people/people';
import { claimDue, format, useRates } from '../rates/rates';
import { useFloor, useLate } from '../settings/settings';
import { counts, useClaims, useTags } from './claims';
import { useFigures } from '../locale/locale';

// For every tag ever used on the sheet, its due-total: the due figures of the claims that count (OPEN, PENDING and
// SETTLED; not an open one dated within its person's hold, nor a deferred one) which carry it, added up — a claim with
// two tags counts in both, and an n/a figure adds nothing. A claim carries its own tags and its person's: a tag both
// carry counts it once.
function TagTotals({ sheet }: { sheet: string }) {
  const fig = useFigures();
  const tags = useTags(sheet).data ?? [];
  const claims = useClaims(sheet).data ?? [];
  const people = usePeople(sheet).data ?? [];
  const rates = useRates(sheet).data;
  const floor = useFloor(sheet);
  const late = useLate(sheet);
  const totals = new Map<string, bigint>(tags.map((t) => [t, 0n]));
  for (const p of people) {
    const held = heldOf(p);
    const grades = gradesOf(p);
    for (const c of claims) {
      if (c.personId !== p.id) continue;
      // the claim's own tags and its person's, each counted once
      const carried = new Set([...(c.tags ?? []), ...(p.tags ?? [])]);
      if (!carried.size || !counts(c, held)) continue;
      const due = claimDue(c, grades, rates, floor, late) ?? 0n;
      for (const t of carried) totals.set(t, (totals.get(t) ?? 0n) + due);
    }
  }
  return (
    <section data-testid="tag-totals">
      <h2>Due by tag</h2>
      <table>
        <thead>
          <tr>
            <th>Tag</th>
            <th>Due total</th>
          </tr>
        </thead>
        <tbody>
          {tags.map((t) => (
            <tr key={t}>
              <td>{t}</td>
              <td data-testid={`tag-${t}-due-total`}>{fig(format(totals.get(t) ?? 0n))}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

export const contribution = HomePage.fill({ order: 41, Component: TagTotals });
