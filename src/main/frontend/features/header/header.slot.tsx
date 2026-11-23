import { SheetMain } from '../../slots/defs/sheetMain';
import { useClaims } from '../claims/claims';
import { usePeople } from '../people/people';
import { showHundredths } from '../rates/rates';
import { useSheetDueTotal } from '../rates/rates.slot';
import { STATUSES, statusCount } from '../summary/summary.slot';
import { useSheetOverdue } from '../terms/terms.slot';

/**
 * The sheet's header counters, shown at all times: the people on the sheet (retired included),
 * the claims in each status (as the summary counts them), and the sheet's due- and overdue-totals
 * (as the rollups show them).
 */
function Header({ sheetId, user }: { sheetId: string; user: string }) {
  const people = usePeople(sheetId).data ?? [];
  const claims = useClaims(sheetId).data ?? [];
  const due = useSheetDueTotal(sheetId, user);
  const overdue = useSheetOverdue(sheetId, user);
  return (
    <header data-testid="header">
      <span>
        People: <strong data-testid="header-people-count">{people.length}</strong>
      </span>
      {STATUSES.map((s) => (
        <span key={s}>
          {' '}
          {s}: <strong data-testid={`header-claims-${s}-count`}>{statusCount(claims, s)}</strong>
        </span>
      ))}{' '}
      <span>
        Due total: <strong data-testid="header-due-total">{showHundredths(due)}</strong>
      </span>{' '}
      <span>
        Overdue total: <strong data-testid="header-overdue-total">{showHundredths(overdue.total)}</strong>
      </span>
    </header>
  );
}

export const contribution = SheetMain.fill({ order: 1, Component: Header });
