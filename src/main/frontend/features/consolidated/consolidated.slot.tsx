import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { SheetPanels } from '../../slots/defs/sheetPanels';
import { dueKey } from '../due/due';
import { GRADES } from '../people/people';

/** The consolidated figures over the sheet and all its descendants. */
type Consolidated = {
  people: number;
  total: string;
  overdueTotal: string;
  /** Per grade, the due-totals of the people on it (retired left out), added up over the tree. */
  grades: Record<string, string>;
  /** Per status, the number of claims in it over the tree. */
  statuses: Record<string, number>;
};

/** The claim statuses counted, in the order shown (the summary's statuses). */
const STATUSES = ['DRAFT', 'OPEN', 'PENDING', 'SETTLED', 'VOID', 'REVIEW'] as const;

/**
 * Query key for the consolidated figures; under dueKey (so under sheetKey), so whatever
 * invalidates what is due, and every re-load, re-reads it.
 */
const consolidatedKey = (sheet: string) => [...dueKey(sheet), 'consolidated'] as const;

/**
 * Consolidated figures over the sheet and all its descendants (a sheet's children are the sheets
 * naming it as their parent): the number of people, each counted once across the tree (matching
 * names or aliases are one person), and the due-total and overdue-total trimmed once over every
 * person of the tree (the single highest and lowest left out when three or more have a figure).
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
      {GRADES.map((g) => (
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
