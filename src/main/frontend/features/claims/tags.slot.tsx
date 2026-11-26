import { SheetBody } from '../../slots/defs/sheetBody';
import { gradeOn, holdsOf, usePeople } from '../people/usePeople';
import { claimDue, sumSkippingNa, useLate, useRates } from '../rates/useRates';
import { useSettings } from '../access/useAccess';
import { counts, tagsOf, useClaims, useTags } from './useClaims';

// For every tag ever used on the sheet: the due of the claims that count which carry it, added up
// (skipping n/a). A claim counts for a tag when it or its person carries it (once). A claim with two
// tags counts in both.
// A person's tags, as listed (comma and space separated; blank: none).
const personTags = (p: { tags?: string | null }) =>
  (p.tags ?? '').split(',').map((t) => t.trim()).filter((t) => t !== '');

function TagTotals({ sheetId }: { sheetId: string; user: string }) {
  const tags = useTags(sheetId);
  const claims = useClaims(sheetId);
  const people = usePeople(sheetId);
  const rates = useRates(sheetId);
  const floor = useSettings(sheetId).data?.floor;
  const late = useLate(sheetId);
  const byId = new Map((people.data ?? []).map((p) => [p.id, p]));
  const holds = holdsOf(people.data);
  const counted = (claims.data ?? []).filter((c) => counts(c, holds) && byId.has(c.personId));
  const totals = (tags.data ?? []).map((tag) => ({
    tag,
    total: sumSkippingNa(
      counted
        .filter((c) => (tagsOf(c).includes(tag) || personTags(byId.get(c.personId)!).includes(tag)))
        .map((c) => claimDue(c, rates.data, gradeOn(byId.get(c.personId)!, c.date), floor, late)),
    ),
  }));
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
          {totals.map(({ tag, total }) => (
            <tr key={tag} data-testid={`tag-${tag}`}>
              <td>{tag}</td>
              <td data-testid={`tag-${tag}-due-total`}>{total}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 32, Component: TagTotals });
