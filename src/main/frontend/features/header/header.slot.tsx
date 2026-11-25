import { STATUSES, useSheetTotals, useStatusCounts } from '../claims/useSheetTotals';
import { usePeople } from '../people/usePeople';
import { showHundredths } from '../rates/useRates';
import { SheetBody } from '../../slots/defs/sheetBody';

/**
 * The sheet's header counters, shown first and at all times: how many people are on the sheet (retired
 * people included), how many claims are in each status (the summary's counts) and the sheet's due-total
 * and overdue-total (the sheet's totals). Each is worked out by the same code as the figure it repeats.
 */
function Header({ sheetId }: { sheetId: string }) {
  const people = usePeople(sheetId).data ?? [];
  const byStatus = useStatusCounts(sheetId);
  const { dueTotal, overdueTotal } = useSheetTotals(sheetId);
  return (
    <header data-testid="header">
      People: <strong data-testid="header-people-count">{people.length}</strong>
      {STATUSES.map((s) => (
        <span key={s}>
          {' '}
          {s}: <strong data-testid={`header-claims-${s}-count`}>{byStatus[s]}</strong>
        </span>
      ))}{' '}
      Due total: <strong data-testid="header-due-total">{showHundredths(dueTotal)}</strong>{' '}
      Overdue total: <strong data-testid="header-overdue-total">{showHundredths(overdueTotal)}</strong>
    </header>
  );
}

export const contribution = SheetBody.fill({ order: -10, Component: Header });
