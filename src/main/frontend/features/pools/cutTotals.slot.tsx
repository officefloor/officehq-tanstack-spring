import { PersonRow } from '../../slots/defs/personRow';
import { SheetBody } from '../../slots/defs/sheetBody';
import { amount, cutTotals, usePools } from './pools';
import { Fig } from '../locale/Fig';
import { usePeople } from '../people/people';
import { trimmedSum } from '../claims/claims';

/** A person's cut total. */
function PersonCutTotal({ sheet, personId }: { sheet: string; personId: number }) {
  const pools = usePools(sheet);
  return (
    <td>
      Cut total{' '}
      <span data-testid="person-cut-total"><Fig>{pools.data ? amount(cutTotals(pools.data).get(personId) ?? 0n) : ''}</Fig></span>
    </td>
  );
}

/** The sheet's cut total: everyone's cut totals (0.00 when none) added up, trimmed (the single highest and lowest
 *  left out when three or more have one). */
function SheetCutTotal({ sheet }: { sheet: string }) {
  const pools = usePools(sheet);
  const people = usePeople(sheet);
  const loaded = pools.data && people.data;
  const cuts = cutTotals(pools.data ?? []);
  const total = loaded ? trimmedSum(people.data!.map((p) => cuts.get(p.id) ?? 0n)) : 0n;
  return (
    <section data-testid="rollup-cuts">
      Cut total <strong data-testid="rollup-cut-total"><Fig>{loaded ? amount(total) : ''}</Fig></strong>
    </section>
  );
}

export const contributions = [
  PersonRow.fill({ order: 11, Component: PersonCutTotal }),
  SheetBody.fill({ order: 20.5, Component: SheetCutTotal }),
];
