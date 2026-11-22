import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { SheetPanels } from '../../slots/defs/sheetPanels';
import { dueKey } from '../due/due';

/** The consolidated figures over the sheet and all its descendants. */
type Consolidated = { people: number; total: string; overdueTotal: string };

/**
 * Query key for the consolidated figures; under dueKey (so under sheetKey), so whatever
 * invalidates what is due, and every re-load, re-reads it.
 */
const consolidatedKey = (sheet: string) => [...dueKey(sheet), 'consolidated'] as const;

/**
 * Consolidated figures over the sheet and all its descendants (a sheet's children are the sheets
 * naming it as their parent): the number of people, and each sheet's due-total and overdue-total
 * as that sheet shows them, added up. A sheet with no children shows its own figures.
 */
function ConsolidatedFigures({ sheet }: { user: string; sheet: string }) {
  const figures = useQuery({
    queryKey: consolidatedKey(sheet),
    queryFn: () => getJson<Consolidated>(`/api/sheets/${encodeURIComponent(sheet)}/consolidated`),
  });
  const d = figures.data;

  return (
    <section data-testid="consolidated">
      <span>
        Consolidated people: <strong data-testid="consolidated-people-count">{d ? String(d.people) : ''}</strong>
      </span>
      <span>
        {' '}
        Consolidated due total: <strong data-testid="consolidated-due-total">{d?.total ?? ''}</strong>
      </span>
      <span>
        {' '}
        Consolidated overdue total:{' '}
        <strong data-testid="consolidated-overdue-total">{d?.overdueTotal ?? ''}</strong>
      </span>
    </section>
  );
}

export const contribution = SheetPanels.fill({ order: -9, Component: ConsolidatedFigures });
