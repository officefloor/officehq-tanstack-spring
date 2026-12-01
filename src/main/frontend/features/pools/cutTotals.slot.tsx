import { PersonRow } from '../../slots/defs/personRow';
import { SheetBody } from '../../slots/defs/sheetBody';
import { amount, cutTotals, usePools } from './pools';
import { Fig } from '../locale/Fig';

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

/** The sheet's cut total: everyone's cut totals added up. */
function SheetCutTotal({ sheet }: { sheet: string }) {
  const pools = usePools(sheet);
  let total = 0n;
  for (const n of cutTotals(pools.data ?? []).values()) total += n;
  return (
    <section data-testid="rollup-cuts">
      Cut total <strong data-testid="rollup-cut-total"><Fig>{pools.data ? amount(total) : ''}</Fig></strong>
    </section>
  );
}

export const contributions = [
  PersonRow.fill({ order: 11, Component: PersonCutTotal }),
  SheetBody.fill({ order: 20.5, Component: SheetCutTotal }),
];
