import { SheetPanels } from '../../slots/defs/sheetPanels';
import { useClaims } from '../claims/claims';
import { useDues } from '../due/due';
import { usePeople } from '../people/people';

/** The claim statuses the header counts, in the order shown (the summary's statuses). */
const STATUSES = ['DRAFT', 'OPEN', 'PENDING', 'SETTLED', 'VOID'] as const;

/**
 * The sheet's header counters, shown above every panel: how many people are on the sheet (retired
 * people included), how many claims are in each status, and the sheet's due-total and
 * overdue-total. Each reads the same query as the figure it repeats, so they always agree.
 */
function HeaderCounters({ sheet }: { user: string; sheet: string }) {
  const people = usePeople(sheet);
  const claims = useClaims(sheet);
  const dues = useDues(sheet);

  return (
    <header data-testid="header">
      <span>
        People: <strong data-testid="header-people-count">{people.data ? String(people.data.length) : ''}</strong>
      </span>
      {STATUSES.map((s) => (
        <span key={s}>
          {' '}
          {s}:{' '}
          <strong data-testid={`header-claims-${s}-count`}>
            {claims.data ? String(claims.data.filter((c) => c.status === s).length) : ''}
          </strong>
        </span>
      ))}
      <span>
        {' '}
        Due total: <strong data-testid="header-due-total">{dues.data?.total ?? ''}</strong>
      </span>
      <span>
        {' '}
        Overdue total: <strong data-testid="header-overdue-total">{dues.data?.overdue.total ?? ''}</strong>
      </span>
    </header>
  );
}

export const contribution = SheetPanels.fill({ order: -10, Component: HeaderCounters });
