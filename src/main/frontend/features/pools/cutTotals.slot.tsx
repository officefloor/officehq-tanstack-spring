import { useFigure } from '../locale/useLocale';
import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import { SheetBody } from '../../slots/defs/sheetBody';
import type { Person } from '../people/usePeople';
import { showHundredths } from '../rates/useRates';
import { cutTotalOf, usePools } from './usePools';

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
