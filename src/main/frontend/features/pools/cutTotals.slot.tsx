import { PersonHead, PersonRow } from '../../slots/defs/personRow';
import { SheetView } from '../../slots/defs/sheetView';
import { usePeople } from '../people/usePeople';
import { hundredths, money, trimmedSum } from '../rates/useRates';
import { usePools } from './usePools';
import { Fig } from '../locale/Fig';

/**
 * A person's cut total in hundredths: their cuts (as shown) across every pool they are a member
 * of, added up; a pool that shows no cuts adds nothing.
 */
export function useCutTotals(sheetId: string): (personId: number) => bigint {
  const pools = usePools(sheetId).data ?? [];
  return (personId) => {
    let total = 0n;
    for (const pool of pools) {
      for (const m of pool.members) {
        if (m.personId === personId && m.cut !== null) total += hundredths(m.cut);
      }
    }
    return total;
  };
}

function CutTotalHead() {
  return <th>Cut total</th>;
}

function PersonCutTotal({ sheetId, personId }: { sheetId: string; personId: number }) {
  const cutOf = useCutTotals(sheetId);
  return <td data-testid="person-cut-total"><Fig v={money(cutOf(personId))} /></td>;
}

/** The sheet's cut total: everyone's cut total added up, leaving out the single highest and lowest
 *  when three or more people have one. */
function SheetCutTotal({ sheetId }: { sheetId: string }) {
  const people = usePeople(sheetId).data ?? [];
  const cutOf = useCutTotals(sheetId);
  return (
    <p>
      Cut total: <strong data-testid="rollup-cut-total"><Fig v={money(trimmedSum(people.map((p) => cutOf(p.id))))} /></strong>
    </p>
  );
}

export const contributions = [
  PersonHead.fill({ order: 15.7, Component: CutTotalHead }),
  PersonRow.fill({ order: 15.7, Component: PersonCutTotal }),
  SheetView.fill({ order: 21.6, Component: SheetCutTotal }),
];
