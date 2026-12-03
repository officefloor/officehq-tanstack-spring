import { SheetView } from '../../slots/defs/sheetView';
import { gradeOn, usePeople } from '../people/usePeople';
import { money, useClaimDue } from '../rates/useRates';
import { countsLive, heldIdsOf, useClaims, useSheetTags } from './useClaims';
import { Fig } from '../locale/Fig';

/**
 * For every tag ever used on the sheet, its due-total: the dues shown of the claims that count
 * live and carry the tag, or whose person carries it, counted once (n/a ones add nothing); a claim
 * with two tags counts in both.
 */
function TagTotals({ sheetId }: { sheetId: string }) {
  const tags = useSheetTags(sheetId).data ?? [];
  const claims = useClaims(sheetId).data ?? [];
  const people = usePeople(sheetId).data ?? [];
  const dueOfClaim = useClaimDue(sheetId);
  const heldIds = heldIdsOf(people);
  const totals = new Map<string, bigint>(tags.map((t) => [t, 0n]));
  for (const c of claims) {
    if (!countsLive(c, heldIds)) continue;
    const person = people.find((p) => p.id === c.personId);
    const carried = new Set([...(c.tags ?? []), ...(person?.tags ?? [])]);
    if (carried.size === 0) continue;
    const due = dueOfClaim(c, gradeOn(person, c.date)) ?? 0n;
    for (const t of carried) totals.set(t, (totals.get(t) ?? 0n) + due);
  }
  if (totals.size === 0) return null;
  return (
    <table data-testid="tag-totals">
      <thead>
        <tr>
          <th>Tag</th>
          <th>Due</th>
        </tr>
      </thead>
      <tbody>
        {[...totals.keys()].sort().map((t) => (
          <tr key={t}>
            <td>{t}</td>
            <td data-testid={`tag-${t}-due-total`}><Fig v={money(totals.get(t)!)} /></td>
          </tr>
        ))}
      </tbody>
    </table>
  );
}

export const contribution = SheetView.fill({ order: 21.7, Component: TagTotals });
