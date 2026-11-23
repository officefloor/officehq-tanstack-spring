import { SheetPanels } from '../../slots/defs/sheetPanels';
import { useConsolidated } from './consolidated';
import { GRADES } from '../people/people';

/** The claim statuses counted, in the order shown (the summary's statuses). */
const STATUSES = ['DRAFT', 'OPEN', 'PENDING', 'SETTLED', 'VOID', 'REVIEW'] as const;

/**
 * Consolidated figures over the sheet and all its descendants (a sheet's children are the sheets
 * naming it as their parent): the number of people, each counted once across the tree (matching
 * names or aliases are one person), and the due-total and overdue-total trimmed once over every
 * person of the tree (the single highest and lowest left out when three or more have a figure),
 * and the settled-total, open-total and cut total trimmed the same way.
 */
function ConsolidatedFigures({ sheet }: { user: string; sheet: string }) {
  const figures = useConsolidated(sheet);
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
      <span>
        {' '}
        Consolidated settled total:{' '}
        <strong data-testid="consolidated-settled-total">{d?.settledTotal ?? ''}</strong>
      </span>
      <span>
        {' '}
        Consolidated open total: <strong data-testid="consolidated-open-total">{d?.openTotal ?? ''}</strong>
      </span>
      <span>
        {' '}
        Consolidated cut total: <strong data-testid="consolidated-cut-total">{d?.cutTotal ?? ''}</strong>
      </span>
      {(d ? Object.keys(d.grades) : [...GRADES]).map((g) => (
        <span key={g}>
          {' '}
          Grade {g} due total:{' '}
          <strong data-testid={`consolidated-grade-${g}-due-total`}>{d ? (d.grades[g] ?? '0.00') : ''}</strong>
        </span>
      ))}
      {STATUSES.map((s) => (
        <span key={s}>
          {' '}
          {s}:{' '}
          <strong data-testid={`consolidated-status-${s}-count`}>{d ? String(d.statuses[s] ?? 0) : ''}</strong>
        </span>
      ))}
    </section>
  );
}

export const contribution = SheetPanels.fill({ order: -9, Component: ConsolidatedFigures });
