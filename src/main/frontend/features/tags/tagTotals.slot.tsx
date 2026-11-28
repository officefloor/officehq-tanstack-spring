import { HomeMain } from '../../slots/defs/homeMain';
import { gradeOn, usePeople } from '../people/people';
import { counts, heldIds, tagsOf, useClaims, useSheetTags } from '../claims/claims';
import { claimDue, sumKnown, useRates } from '../rates/rates';
import { useSheetFloor, useSheetLate } from '../sheet/sheet';
import { useFig } from '../locale/locale';

// The sheet's due-total per tag, for every tag ever used on the sheet: the due figures (as each
// claim's row shows it) of the claims that count which carry the tag, added up (an n/a adds
// nothing; 0.00 with none). A claim with several tags counts toward each of them. A claim carries a
// tag when it or its person does, and counts toward that tag once.

const personTags = (p: { tags: string | null }) => (p.tags ? p.tags.split(',') : []);

function TagTotals() {
  const fig = useFig();
  const tags = useSheetTags();
  const people = usePeople();
  const claims = useClaims();
  const rates = useRates();
  const floor = useSheetFloor();
  const late = useSheetLate();
  const ready = tags.isSuccess && people.isSuccess && claims.isSuccess && rates.isSuccess && floor !== '' && late !== undefined;
  if (!ready) return <section data-testid="tag-totals" />;

  const held = heldIds(people.data);
  const byId = new Map(people.data.map((p) => [p.id, p]));
  const counted = claims.data.filter((c) => byId.has(c.personId) && counts(c, held));
  return (
    <section data-testid="tag-totals">
      <h2>Due by tag</h2>
      <table>
        <tbody>
          {tags.data.map((tag) => {
            const due = sumKnown(
              counted
                .filter((c) => tagsOf(c).includes(tag) || personTags(byId.get(c.personId)!).includes(tag))
                .map((c) => claimDue(c, gradeOn(byId.get(c.personId)!, c.date), rates.data, floor, late)),
            );
            return (
              <tr key={tag} data-testid={`tag-${tag}`}>
                <td>{tag}</td>
                <td data-testid={`tag-${tag}-due-total`}>{fig(due)}</td>
              </tr>
            );
          })}
        </tbody>
      </table>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 28, Component: TagTotals });
