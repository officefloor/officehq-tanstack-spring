import { useFigure } from '../locale/useLocale';
import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import { SheetBody } from '../../slots/defs/sheetBody';
import type { Person } from '../people/usePeople';
import { hundredths, showHundredths } from '../rates/useRates';
import type { Pool } from './usePools';
import { usePools } from './usePools';

/**
 * A person's cut total: their cuts across every pool they are a member of, added up. A pool that
 * shows no cut (unbalanced, or no pot) adds nothing.
 */
export function cutTotalOf(pools: Pool[], personId: number | null): bigint {
  let total = 0n;
  for (const pool of pools) {
    for (const m of pool.members) {
      if (m.poolName !== null || m.cut === null) continue;
      if (personId === null || m.personId === personId) total += hundredths(m.cut);
    }
  }
  return total;
}

function PersonCutTotal({ sheetId, person }: { sheetId: string; person: Person }) {
  const fig = useFigure();
  const pools = usePools(sheetId).data ?? [];
  return <td data-testid="person-cut-total">{fig(showHundredths(cutTotalOf(pools, person.id)))}</td>;
}

/** The sheet's cut total: everyone's cut total added up. */
function SheetCutTotal({ sheetId }: { sheetId: string }) {
  const fig = useFigure();
  const pools = usePools(sheetId).data ?? [];
  return (
    <p>
      Cut total: <strong data-testid="rollup-cut-total">{fig(showHundredths(cutTotalOf(pools, null)))}</strong>
    </p>
  );
}

export const contributions = [
  PersonColumns.fill({ order: 9.6, Component: () => <th>Cut total</th> }),
  PersonCells.fill({ order: 9.6, Component: PersonCutTotal }),
  SheetBody.fill({ order: 20.5, Component: SheetCutTotal }),
];
