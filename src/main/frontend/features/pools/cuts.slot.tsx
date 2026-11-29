import { HomePage } from '../../slots/defs/homePage';
import { PeopleHead, PersonCells } from '../../slots/defs/personRow';
import { format, hundredths } from '../rates/rates';
import { usePools, type Pool } from './pools';
import { useFigures } from '../locale/locale';

/** A person's cut total in hundredths: their cuts across every pool they are a member of, added up; a pool that shows
 *  no cut for them (unbalanced, or no pot) adds nothing. */
export function personCutTotal(pools: Pool[], personId: number): bigint {
  let sum = 0n;
  for (const pool of pools) {
    for (const m of pool.members) {
      if (m.pool == null && m.personId === personId && m.cut != null) sum += hundredths(m.cut);
    }
  }
  return sum;
}

/** The sheet's cut total in hundredths: everyone's cut total added up (every person member's cut, in every pool). */
export function sheetCutTotal(pools: Pool[]): bigint {
  let sum = 0n;
  for (const pool of pools) {
    for (const m of pool.members) {
      if (m.pool == null && m.personId != null && m.cut != null) sum += hundredths(m.cut);
    }
  }
  return sum;
}

function CutHead() {
  return <th>Cut total</th>;
}

function PersonCutTotal({ sheet, personId }: { sheet: string; personId: number }) {
  const fig = useFigures();
  const pools = usePools(sheet);
  return <td data-testid="person-cut-total">{fig(format(personCutTotal(pools.data ?? [], personId)))}</td>;
}

function CutTotal({ sheet }: { sheet: string }) {
  const fig = useFigures();
  const pools = usePools(sheet);
  return (
    <p>
      Cut total: <strong data-testid="rollup-cut-total">{fig(format(sheetCutTotal(pools.data ?? [])))}</strong>
    </p>
  );
}

export const contributions = [
  PeopleHead.fill({ order: 40, Component: CutHead }),
  PersonCells.fill({ order: 40, Component: PersonCutTotal }),
  HomePage.fill({ order: 31.5, Component: CutTotal }),
];
