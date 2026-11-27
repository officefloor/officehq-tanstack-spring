import { SheetBody } from '../../slots/defs/sheetBody';
import { findByNameOrAlias, usePeople } from '../people/usePeople';
import { useStatusCounts } from '../summary/summary.slot';
import { usePeopleDueSum, usePersonDueTotal, useSheetDueTotal } from '../rates/rates.slot';
import { useWatched } from '../people/useWatched';
import { usePersonOverdueTotal, useSheetOverdue } from '../claims/overdue.slot';
import { useCrews } from '../crews/useCrews';
import { useClaims } from '../claims/useClaims';

// The sheet's header counters, shown at the top of the sheet at all times. Each repeats a figure
// shown elsewhere and is worked out by the same hook: the people on the sheet (retired included),
// the summary's claim count per status, and the sheet's due-total and overdue-total. Then the
// signed-in user's own figures: the due-total and overdue-total of the person on the sheet who has
// the user's name (by name, else alias, as names are compared), blank when there is no such person.
// Last, the user's crew total: the due-totals of the crews that person leads, added up; blank when
// there is no such person or they lead no crew. Then how many REVIEW claims are assigned to the user.
// Last, the user's watched total: the due-totals of the people the user watches, added up (0.00
// when watching no one).
function Header({ sheetId, user }: { sheetId: string; user: string }) {
  const people = usePeople(sheetId);
  const statusCounts = useStatusCounts(sheetId);
  const dueTotal = useSheetDueTotal(sheetId);
  const overdue = useSheetOverdue(sheetId);
  const me = findByNameOrAlias(people.data, user);
  const myDue = usePersonDueTotal(sheetId, me);
  const myOverdue = usePersonOverdueTotal(sheetId, me);
  const crews = useCrews(sheetId);
  const led = me ? (crews.data ?? []).filter((c) => c.leadId === me.id) : [];
  const myCrewDue =
    led.length === 0
      ? ''
      : (led.reduce((cents, c) => cents + Math.round(Number(c.dueTotal) * 100), 0) / 100).toFixed(2);
  const claims = useClaims(sheetId);
  const myReviews = (claims.data ?? []).filter(
    (c) => c.status === 'REVIEW' && c.reviewAssigned != null && c.reviewAssigned === user.trim(),
  ).length;
  const watched = useWatched(sheetId, user);
  const watchedDue = usePeopleDueSum(sheetId, watched.data);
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
      {' · '}
      <span>
        My crew total: <strong data-testid="my-crew-due-total">{myCrewDue}</strong>
      </span>
      {' · '}
      <span>
        My reviews: <strong data-testid="my-reviews-count">{myReviews}</strong>
      </span>
      {' · '}
      <span>
        Watched total: <strong data-testid="watched-due-total">{watchedDue}</strong>
      </span>
    </header>
  );
}

export const contribution = SheetBody.fill({ order: -100, Component: Header });
