import { HomeMain } from '../../slots/defs/homeMain';
import { usePeople } from '../people/people';
import { fromCents } from '../rates/rates';
import { useClaims } from '../claims/claims';
import { STATUSES, statusCounts, useSheetTotals } from '../claims/totals';

// The sheet's header counters, shown at the top at all times. Each repeats a figure shown elsewhere
// and is computed by the same code: the people on the sheet (retired included), the claims per
// status (as the summary counts them), and the sheet's due- and overdue-totals (as the rollup).
function Header({ sheetId }: { sheetId: string }) {
  const people = usePeople(sheetId).data ?? [];
  const byStatus = statusCounts(useClaims(sheetId).data ?? []);
  const totals = useSheetTotals(sheetId);
  return (
    <header data-testid="header">
      <span>
        People: <strong data-testid="header-people-count">{people.length}</strong>
      </span>
      {STATUSES.map((s) => (
        <span key={s}>
          {' · '}
          {s}: <strong data-testid={`header-claims-${s}-count`}>{byStatus[s]}</strong>
        </span>
      ))}
      <span>
        {' · '}Due: <strong data-testid="header-due-total">{fromCents(totals.dueCents)}</strong>
      </span>
      <span>
        {' · '}Overdue: <strong data-testid="header-overdue-total">{fromCents(totals.overdueCents)}</strong>
      </span>
    </header>
  );
}

export const contribution = HomeMain.fill({ order: 0, Component: Header });
