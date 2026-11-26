import { useFigure } from '../locale/useLocale';
import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import { SheetBody } from '../../slots/defs/sheetBody';
import type { Person } from '../people/usePeople';
import { showHundredths } from '../rates/useRates';
import { trimmedSum } from '../claims/useSheetTotals';
import { usePeople } from '../people/usePeople';
import { cutFiguresOf, cutTotalOf, usePools } from './usePools';

function PersonCutTotal({ sheetId, person }: { sheetId: string; person: Person }) {
  const fig = useFigure();
  const pools = usePools(sheetId).data ?? [];
  return <td data-testid="person-cut-total">{fig(showHundredths(cutTotalOf(pools, person.id)))}</td>;
}

/** The sheet's cut total: everyone's cut total trimmed and added up (see trimmedSum). */
function SheetCutTotal({ sheetId }: { sheetId: string }) {
  const fig = useFigure();
  const pools = usePools(sheetId).data ?? [];
  const people = usePeople(sheetId).data ?? [];
  return (
    <p>
      Cut total: <strong data-testid="rollup-cut-total">{fig(showHundredths(trimmedSum(cutFiguresOf(pools, people))))}</strong>
    </p>
  );
}

export const contributions = [
  PersonColumns.fill({ order: 9.6, Component: () => <th>Cut total</th> }),
  PersonCells.fill({ order: 9.6, Component: PersonCutTotal }),
  SheetBody.fill({ order: 20.5, Component: SheetCutTotal }),
];
