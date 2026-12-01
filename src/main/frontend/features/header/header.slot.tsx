import { SheetView } from '../../slots/defs/sheetView';
import { useSheetOverdue } from '../overdue/overdue.slot';
import { usePeople } from '../people/usePeople';
import { useSheetDueTotal } from '../rates/rates.slot';
import { money } from '../rates/useRates';
import { STATUSES, useStatusCounts } from '../summary/summary.slot';

/**
 * The sheet's header counters, shown at the top at all times. Each repeats a figure shown
 * elsewhere, worked out by the same hook: the people on the sheet (retired ones included), the
 * summary's claim count per status, and the sheet's due-total and overdue-total.
 */
function HeaderCounters({ sheetId }: { sheetId: string }) {
  const people = usePeople(sheetId).data ?? [];
  const countOf = useStatusCounts(sheetId);
  const due = useSheetDueTotal(sheetId);
  const overdue = useSheetOverdue(sheetId).total;
  return (
    <header data-testid="header-counters">
      <span>
        People: <strong data-testid="header-people-count">{people.length}</strong>
      </span>
      {STATUSES.map((s) => (
        <span key={s}>
          {' '}
          {s}: <strong data-testid={`header-claims-${s}-count`}>{countOf(s)}</strong>
        </span>
      ))}
      <span>
        {' '}
        Due total: <strong data-testid="header-due-total">{money(due)}</strong>
      </span>
      <span>
        {' '}
        Overdue total: <strong data-testid="header-overdue-total">{money(overdue)}</strong>
      </span>
    </header>
  );
}

export const contribution = SheetView.fill({ order: -100, Component: HeaderCounters });
