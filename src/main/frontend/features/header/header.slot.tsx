import { SheetBody } from '../../slots/defs/sheetBody';
import { usePeople } from '../people/usePeople';
import { useStatusCounts } from '../summary/summary.slot';
import { useSheetDueTotal } from '../rates/rates.slot';
import { useSheetOverdue } from '../claims/overdue.slot';

// The sheet's header counters, shown at the top of the sheet at all times. Each repeats a figure
// shown elsewhere and is worked out by the same hook: the people on the sheet (retired included),
// the summary's claim count per status, and the sheet's due-total and overdue-total.
function Header({ sheetId }: { sheetId: string; user: string }) {
  const people = usePeople(sheetId);
  const statusCounts = useStatusCounts(sheetId);
  const dueTotal = useSheetDueTotal(sheetId);
  const overdue = useSheetOverdue(sheetId);
  return (
    <header data-testid="sheet-header">
      <span>
        People: <strong data-testid="header-people-count">{(people.data ?? []).length}</strong>
      </span>
      {statusCounts.map(({ status, count }) => (
        <span key={status}>
          {' · '}
          {status}: <strong data-testid={`header-claims-${status}-count`}>{count}</strong>
        </span>
      ))}
      {' · '}
      <span>
        Due total: <strong data-testid="header-due-total">{dueTotal}</strong>
      </span>
      {' · '}
      <span>
        Overdue total: <strong data-testid="header-overdue-total">{overdue.total}</strong>
      </span>
    </header>
  );
}

export const contribution = SheetBody.fill({ order: -100, Component: Header });
