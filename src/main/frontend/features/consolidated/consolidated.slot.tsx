import { SheetBody } from '../../slots/defs/sheetBody';
import { useConsolidated } from './consolidated';
import { Fig } from '../locale/Fig';

/** The sheet's consolidated figures, over it and all its descendants; a sheet with no children
 *  shows its own figures here. */
function ConsolidatedFigures({ sheet }: { sheet: string }) {
  const figures = useConsolidated(sheet);
  const data = figures.data;
  return (
    <section data-testid="consolidated">
      Consolidated: people <strong data-testid="consolidated-people-count"><Fig>{data ? data.people : ''}</Fig></strong>{' '}
      due total <strong data-testid="consolidated-due-total"><Fig>{data ? data.dueTotal : ''}</Fig></strong>{' '}
      overdue total <strong data-testid="consolidated-overdue-total"><Fig>{data ? data.overdueTotal : ''}</Fig></strong>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 0.5, Component: ConsolidatedFigures });
