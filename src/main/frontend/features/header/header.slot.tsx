import { SheetView } from '../../slots/defs/sheetView';
import { useOverdue, useSheetOverdue } from '../overdue/overdue.slot';
import { usePeople } from '../people/usePeople';
import { useDueTotals, useSheetDueTotal } from '../rates/rates.slot';
import { money } from '../rates/useRates';
import { STATUSES, useStatusCounts } from '../summary/summary.slot';
import { Fig } from '../locale/Fig';
import { useCrewDueTotal } from '../crews/crews.slot';
import { useCrews } from '../crews/useCrews';
import { useClaims } from '../claims/useClaims';
import { useSession } from '../session/useSession';

/**
 * The sheet's header counters, shown at the top at all times. Each repeats a figure shown
 * elsewhere, worked out by the same hook: the people on the sheet (retired ones included), the
 * summary's claim count per status, and the sheet's due-total and overdue-total. Then the
 * signed-in user's own figures: the due-total and overdue-total of the person on the sheet with
 * their name or alias (as the server compares names), blank when there is no such person; and
 * their crew total: the due-totals of the crews that person leads, added up, blank when they lead none;
 * and how many REVIEW claims on the sheet are assigned to them for review; and their watched total:
 * the due-totals of the people they watch, added up, n/a skipped (0.00 when watching no one).
 */
function HeaderCounters({ sheetId }: { sheetId: string }) {
  const people = usePeople(sheetId).data ?? [];
  const countOf = useStatusCounts(sheetId);
  const due = useSheetDueTotal(sheetId);
  const overdue = useSheetOverdue(sheetId).total;
  const dueOf = useDueTotals(sheetId);
  const overdueOf = useOverdue(sheetId);
  const me = people.find((p) => p.me);
  const myDue = me ? dueOf(me.id) : undefined;
  const myDueText = me === undefined ? '' : myDue === null || myDue === undefined ? 'n/a' : money(myDue);
  const myOverdueText = me === undefined ? '' : money(overdueOf(me.id).total);
  const crews = useCrews(sheetId).data ?? [];
  const crewDueOf = useCrewDueTotal(sheetId);
  const myCrews = me === undefined ? [] : crews.filter((c) => c.lead?.id === me.id);
  const myCrewText = myCrews.length === 0 ? '' : money(myCrews.reduce((sum, c) => sum + crewDueOf(c), 0n));
  const signedIn = useSession().data?.user ?? null;
  const claims = useClaims(sheetId).data ?? [];
  const myReviews = signedIn === null ? 0
    : claims.filter((c) => c.status === 'REVIEW' && c.reviewAssignee === signedIn).length;
  const watchedText = money(people.filter((p) => p.watched).reduce((sum, p) => sum + (dueOf(p.id) ?? 0n), 0n));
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
        Due total: <strong data-testid="header-due-total"><Fig v={money(due)} /></strong>
      </span>
      <span>
        {' '}
        Overdue total: <strong data-testid="header-overdue-total"><Fig v={money(overdue)} /></strong>
      </span>
      <span>
        {' '}
        My due: <strong data-testid="my-due-total"><Fig v={myDueText} /></strong>
      </span>
      <span>
        {' '}
        My overdue: <strong data-testid="my-overdue-total"><Fig v={myOverdueText} /></strong>
      </span>
      <span>
        {' '}
        My crew due: <strong data-testid="my-crew-due-total"><Fig v={myCrewText} /></strong>
      </span>
      <span>
        {' '}
        My reviews: <strong data-testid="my-reviews-count">{myReviews}</strong>
      </span>
      <span>
        {' '}
        Watched due: <strong data-testid="watched-due-total"><Fig v={watchedText} /></strong>
      </span>
    </header>
  );
}

export const contribution = SheetView.fill({ order: -100, Component: HeaderCounters });
