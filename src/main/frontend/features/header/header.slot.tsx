import { SheetBody } from '../../slots/defs/sheetBody';
import { findByNameOrAlias, usePeople } from '../people/usePeople';
import { useStatusCounts } from '../summary/summary.slot';
import { usePersonDueTotal, useSheetDueTotal } from '../rates/rates.slot';
import { usePersonOverdueTotal, useSheetOverdue } from '../claims/overdue.slot';

// The sheet's header counters, shown at the top of the sheet at all times. Each repeats a figure
// shown elsewhere and is worked out by the same hook: the people on the sheet (retired included),
// the summary's claim count per status, and the sheet's due-total and overdue-total. Then the
// signed-in user's own figures: the due-total and overdue-total of the person on the sheet who has
// the user's name (by name, else alias, as names are compared), blank when there is no such person.
function Header({ sheetId, user }: { sheetId: string; user: string }) {
  const people = usePeople(sheetId);
  const statusCounts = useStatusCounts(sheetId);
  const dueTotal = useSheetDueTotal(sheetId);
  const overdue = useSheetOverdue(sheetId);
  const me = findByNameOrAlias(people.data, user);
  const myDue = usePersonDueTotal(sheetId, me);
  const myOverdue = usePersonOverdueTotal(sheetId, me);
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
      {' · '}
      <span>
        My due total: <strong data-testid="my-due-total">{myDue ?? ''}</strong>
      </span>
      {' · '}
      <span>
        My overdue total: <strong data-testid="my-overdue-total">{myOverdue ?? ''}</strong>
      </span>
    </header>
  );
}

export const contribution = SheetBody.fill({ order: -100, Component: Header });
