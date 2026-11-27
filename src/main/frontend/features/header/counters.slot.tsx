import { AppHeader } from '../../slots/defs/appHeader';
import { usePeople } from '../people/people';
import { useClaims } from '../claims/claims';
import { STATUSES } from '../summary/summary.slot';
import { useSheetDueTotal } from '../rates/rates.slot';
import { useSheetOverdue } from '../overdue/overdue.slot';
import { useCurrentSheet, useCurrentUser } from '../session/session';

// The header's counters, shown at all times: the sheet's people (retired included), its claims per
// status (as the summary counts them), and its due-total and overdue-total (as the rollups show them).
// Each repeats a figure computed by the same code that computes the original, so they always agree.
function HeaderCounters() {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const people = usePeople();
  const claims = useClaims();
  const due = useSheetDueTotal();
  const overdue = useSheetOverdue();
  if (!user || !sheet) return null;
  return (
    <div data-testid="header-counters">
      <span>
        People <strong data-testid="header-people-count">{people.isSuccess ? people.data.length : ''}</strong>
      </span>
      {STATUSES.map((s) => (
        <span key={s}>
          {' '}
          {s}{' '}
          <strong data-testid={`header-claims-${s}-count`}>
            {claims.isSuccess ? claims.data.filter((c) => c.status === s).length : ''}
          </strong>
        </span>
      ))}
      <span>
        {' '}
        Due <strong data-testid="header-due-total">{due}</strong>
      </span>
      <span>
        {' '}
        Overdue <strong data-testid="header-overdue-total">{overdue.total}</strong>
      </span>
    </div>
  );
}

export const contribution = AppHeader.fill({ order: 30, Component: HeaderCounters });
