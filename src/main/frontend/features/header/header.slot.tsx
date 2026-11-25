import { Fig } from '../locale/locale';
import { HomeMain } from '../../slots/defs/homeMain';
import { usePeople } from '../people/people';
import { fromCents, showDue } from '../rates/rates';
import { useCurrentUser } from '../session/session';
import { useClaims } from '../claims/claims';
import { STATUSES, findMe, statusCounts, useMyFigures, useSheetTotals } from '../claims/totals';
import { crewDueCents, useCrews } from '../crews/crews';
import { usePeopleDue } from '../people/due';

// The sheet's header counters, shown at the top at all times. Each repeats a figure shown elsewhere
// and is computed by the same code: the people on the sheet (retired included), the claims per
// status (as the summary counts them), and the sheet's due- and overdue-totals (as the rollup).
function Header({ sheetId }: { sheetId: string }) {
  const people = usePeople(sheetId).data ?? [];
  const claims = useClaims(sheetId).data ?? [];
  const byStatus = statusCounts(claims);
  const totals = useSheetTotals(sheetId);
  // The signed-in user's own figures: blank when no person on the sheet has their name.
  const [user] = useCurrentUser();
  const mine = useMyFigures(sheetId, user);
  // The REVIEW claims whose review is assigned to the signed-in user.
  const myReviews = claims.filter((c) => c.status === 'REVIEW' && c.reviewAssignee === user.trim()).length;
  // The user's crew total: the due-totals of the crews led by the person with the user's name, added
  // up (as each crew's row shows it); blank when that person leads no crew.
  const crews = useCrews(sheetId).data ?? [];
  const { dueById } = usePeopleDue(sheetId);
  const me = findMe(people, user);
  const led = me ? crews.filter((c) => c.lead?.id === me.id) : [];
  const myCrewCents = led.length > 0 ? led.reduce((sum, c) => sum + crewDueCents(c, dueById), 0n) : undefined;
  // The user's watched total: the due-totals of the people the user watches, added up (0.00 when
  // watching no one).
  const watchedCents = people.filter((p) => p.watched).reduce((sum, p) => sum + (dueById.get(p.id) ?? 0n), 0n);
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
        {' · '}Due: <strong data-testid="header-due-total"><Fig v={fromCents(totals.dueCents)} /></strong>
      </span>
      <span>
        {' · '}Overdue: <strong data-testid="header-overdue-total"><Fig v={fromCents(totals.overdueCents)} /></strong>
      </span>
      <span>
        {' · '}My due: <strong data-testid="my-due-total"><Fig v={mine ? showDue(mine.dueCents) : ''} /></strong>
      </span>
      <span>
        {' · '}My overdue: <strong data-testid="my-overdue-total"><Fig v={mine ? fromCents(mine.overdueCents) : ''} /></strong>
      </span>
      <span>
        {' · '}My crews: <strong data-testid="my-crew-due-total"><Fig v={myCrewCents !== undefined ? fromCents(myCrewCents) : ''} /></strong>
      </span>
      <span>
        {' · '}Watched due: <strong data-testid="watched-due-total"><Fig v={fromCents(watchedCents)} /></strong>
      </span>
      <span>
        {' · '}My reviews: <strong data-testid="my-reviews-count">{myReviews}</strong>
      </span>
    </header>
  );
}

export const contribution = HomeMain.fill({ order: 0, Component: Header });
